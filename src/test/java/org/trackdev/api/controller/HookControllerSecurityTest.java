package org.trackdev.api.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.trackdev.api.entity.GitHubRepo;
import org.trackdev.api.entity.PullRequest;
import org.trackdev.api.mapper.PullRequestMapper;
import org.trackdev.api.repository.GitHubRepoRepository;
import org.trackdev.api.service.GithubPullRequestClient;
import org.trackdev.api.service.GithubPullRequestClient.GithubPullRequest;
import org.trackdev.api.service.PullRequestService;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

/**
 * The webhook must act only for the projects whose secret signed the payload, on PRs of that repo,
 * and only with the pull request data that GitHub confirms.
 */
@ExtendWith(MockitoExtension.class)
class HookControllerSecurityTest {

    private static final String PR_URL = "https://github.com/org/repo/pull/5";

    @Mock private PullRequestService pullRequestService;
    @Mock private GitHubRepoRepository gitHubRepoRepository;
    @Mock private PullRequestMapper pullRequestMapper;
    @Mock private GithubPullRequestClient githubPullRequestClient;

    private HookController controller;

    @BeforeEach
    void setUp() {
        controller = new HookController();
        controller.pullRequestService = pullRequestService;
        controller.gitHubRepoRepository = gitHubRepoRepository;
        controller.pullRequestMapper = pullRequestMapper;
        controller.githubPullRequestClient = githubPullRequestClient;
        lenient().when(githubPullRequestClient.fetch(any(), eq(5))).thenReturn(github(PR_URL, "abc-1", false));
        List<GitHubRepo> repos = List.of(repo(1L, "secret-1"), repo(2L, "secret-2"), repo(3L, "secret-1"));
        when(gitHubRepoRepository.findByOwnerAndRepoName("org", "repo")).thenReturn(repos);
        lenient().when(pullRequestService.processWebhookEvent(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any())).thenReturn(new PullRequest(PR_URL, "node"));
    }

    @Test
    @DisplayName("every call receives the projects whose secret matches, and only those")
    void signedEvent_actsForSigningProjectsOnly() throws Exception {
        assertEquals(HttpStatus.OK, send(PR_URL, "secret-1"));

        Set<Long> signers = Set.of(1L, 3L);
        verify(pullRequestService).processWebhookEvent(eq(PR_URL), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), eq(signers));
        verify(pullRequestService).unlinkRemovedTasks(PR_URL, Set.of("abc-1"), signers);
        verify(pullRequestService).linkPullRequestToTask(eq("abc-1"), any(PullRequest.class), eq("opened"),
                eq("real-author"), eq(signers));
    }

    @Test
    @DisplayName("a PR url outside the signed repository is rejected")
    void prOfOtherRepository_isRejected() throws Exception {
        assertEquals(HttpStatus.BAD_REQUEST, send("https://github.com/victim/repo/pull/5", "secret-1"));
        assertEquals(HttpStatus.BAD_REQUEST, send("https://evil.example/org/repo/pull/5", "secret-1"));
        assertEquals(HttpStatus.BAD_REQUEST, send("https://github.com/org/repo/pull/6", "secret-1"));

        verifyNoInteractions(pullRequestService, githubPullRequestClient);
    }

    @Test
    @DisplayName("an unknown secret is rejected")
    void wrongSecret_isRejected() throws Exception {
        assertEquals(HttpStatus.UNAUTHORIZED, send(PR_URL, "guess"));

        verifyNoInteractions(pullRequestService, githubPullRequestClient);
    }

    @Test
    @DisplayName("a signed event that says merged is refused when GitHub says it is not")
    void forgedMerge_isRefused() throws Exception {
        assertEquals(HttpStatus.CONFLICT, send(PR_URL, "secret-1", "closed", true, "abc-1"));

        verifyNoInteractions(pullRequestService);
    }

    @Test
    @DisplayName("a merge that GitHub confirms is accepted")
    void realMerge_isAccepted() throws Exception {
        when(githubPullRequestClient.fetch(any(), eq(5))).thenReturn(github(PR_URL, "abc-1", true));

        assertEquals(HttpStatus.OK, send(PR_URL, "secret-1", "closed", true, "abc-1"));

        verify(pullRequestService).processWebhookEvent(any(), any(), any(), any(), any(), any(), eq(true),
                any(), any(), eq("closed"), any(), any());
    }

    @Test
    @DisplayName("an event GitHub does not confirm is refused, merged or not")
    void unconfirmedEvent_isRefused() throws Exception {
        when(githubPullRequestClient.fetch(any(), any())).thenReturn(Optional.empty());

        assertEquals(HttpStatus.BAD_GATEWAY, send(PR_URL, "secret-1", "closed", true, "abc-1"));
        assertEquals(HttpStatus.BAD_GATEWAY, send(PR_URL, "secret-1"));

        verifyNoInteractions(pullRequestService);
    }

    @Test
    @DisplayName("an answer about another pull request is refused")
    void answerForOtherPullRequest_isRefused() throws Exception {
        when(githubPullRequestClient.fetch(any(), any()))
                .thenReturn(github("https://github.com/victim/repo/pull/5", "abc-1", true));

        assertEquals(HttpStatus.BAD_GATEWAY, send(PR_URL, "secret-1", "closed", true, "abc-1"));

        verifyNoInteractions(pullRequestService);
    }

    @Test
    @DisplayName("GitHub's values are used, not the payload's")
    void dataComesFromGithub() throws Exception {
        when(githubPullRequestClient.fetch(any(), eq(5))).thenReturn(github(PR_URL, "real-7", true));

        assertEquals(HttpStatus.OK, send(PR_URL, "secret-2", "edited", false, "fake-9"));

        Set<Long> signers = Set.of(2L);
        verify(pullRequestService).processWebhookEvent(PR_URL, "real-node", 5, "real title", "real-7", "closed", true,
                "org/repo", "real-author", "edited", null, signers);
        verify(pullRequestService).unlinkRemovedTasks(PR_URL, Set.of("real-7"), signers);
        verify(pullRequestService).linkPullRequestToTask(eq("real-7"), any(), any(), any(), eq(signers));
        verify(pullRequestService, never()).linkPullRequestToTask(eq("fake-9"), any(), any(), any(), any());
    }

    @ParameterizedTest(name = "{0}, merged {1}: {2}")
    @DisplayName("the name comes from GitHub, or there is none; never from the payload's sender")
    @CsvSource({
            "opened, false, real-author", "opened, true, real-author",
            "closed, true, real-merger", "closed, false, ",
            "edited, false, ", "edited, true, ",
            "synchronize, false, ", "synchronize, true, ",
            "reopened, false, ", "reopened, true, "})
    void actorComesFromGithub(String action, boolean merged, String actor) throws Exception {
        when(githubPullRequestClient.fetch(any(), eq(5))).thenReturn(github(PR_URL, "abc-1", merged));

        assertEquals(HttpStatus.OK, send(PR_URL, "secret-2", action, merged, "abc-1"));

        Set<Long> signers = Set.of(2L);
        verify(pullRequestService).processWebhookEvent(any(), any(), any(), any(), any(), any(), any(), any(),
                eq("real-author"), eq(action), eq(actor), eq(signers));
        verify(pullRequestService).linkPullRequestToTask(eq("abc-1"), any(PullRequest.class), eq(action),
                eq(actor), eq(signers));
    }

    @Test
    @DisplayName("a merge GitHub gives no name for stays without a name")
    void mergeWithoutName_hasNoActor() throws Exception {
        when(githubPullRequestClient.fetch(any(), eq(5))).thenReturn(Optional.of(new GithubPullRequest(
                "real-node", PR_URL, "real title", "abc-1", "closed", true, "real-author", null)));

        assertEquals(HttpStatus.OK, send(PR_URL, "secret-2", "closed", true, "abc-1"));

        verify(pullRequestService).processWebhookEvent(any(), any(), any(), any(), any(), any(), any(), any(),
                any(), eq("closed"), isNull(), any());
    }

    @Test
    @DisplayName("only the tokens of the signing projects are tried, until one gets an answer")
    void onlySigningProjectsTokensAreUsed() throws Exception {
        when(githubPullRequestClient.fetch(argThat(r -> r != null && r.getProjectId() == 1L), eq(5)))
                .thenReturn(Optional.empty());

        assertEquals(HttpStatus.OK, send(PR_URL, "secret-1"));

        verify(githubPullRequestClient).fetch(argThat(r -> r.getProjectId() == 1L), eq(5));
        verify(githubPullRequestClient).fetch(argThat(r -> r.getProjectId() == 3L), eq(5));
        verifyNoMoreInteractions(githubPullRequestClient);
    }

    private static Optional<GithubPullRequest> github(String htmlUrl, String body, boolean merged) {
        return Optional.of(new GithubPullRequest("real-node", htmlUrl, "real title", body,
                merged ? "closed" : "open", merged, "real-author", merged ? "real-merger" : null));
    }

    private HttpStatus send(String prUrl, String secret) throws Exception {
        return send(prUrl, secret, "opened", false, "abc-1");
    }

    private HttpStatus send(String prUrl, String secret, String action, boolean merged, String body) throws Exception {
        String payload = """
                {"action":"%s","repository":{"full_name":"org/repo"},"sender":{"login":"teammate"},
                 "pull_request":{"number":5,"node_id":"fake-node","html_url":"%s","title":"fake title","body":"%s",
                  "state":"%s","merged":%s,"user":{"login":"fake-author"}}}
                """.formatted(action, prUrl, body, merged ? "closed" : "open", merged);
        Mac hmac = Mac.getInstance("HmacSHA256");
        hmac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String signature = "sha256=" + HexFormat.of().formatHex(hmac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        return (HttpStatus) controller.handlePullRequest(signature, "pull_request", "delivery", payload).getStatusCode();
    }

    private static GitHubRepo repo(Long projectId, String secret) {
        GitHubRepo repo = new GitHubRepo("repo", "https://github.com/org/repo", null, null);
        ReflectionTestUtils.setField(repo, "projectId", projectId);
        repo.setWebhookSecret(secret);
        return repo;
    }
}
