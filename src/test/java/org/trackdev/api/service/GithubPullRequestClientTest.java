package org.trackdev.api.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import org.trackdev.api.entity.GitHubRepo;
import org.trackdev.api.service.GithubPullRequestClient.GithubPullRequest;

import java.net.SocketTimeoutException;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

/**
 * Anything other than a complete answer from GitHub must count as "not confirmed".
 */
class GithubPullRequestClientTest {

    private static final String API_URL = "https://api.github.com/repos/org/repo/pulls/5";

    private GithubPullRequestClient client;
    private MockRestServiceServer github;

    @BeforeEach
    void setUp() {
        client = new GithubPullRequestClient();
        github = MockRestServiceServer.bindTo(
                (RestTemplate) ReflectionTestUtils.getField(client, "restTemplate")).build();
    }

    @Test
    @DisplayName("a complete answer is returned, read with the repository's token")
    void completeAnswer() {
        github.expect(requestTo(API_URL)).andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer made-up-token"))
                .andRespond(withSuccess("""
                        {"node_id":"n","html_url":"https://github.com/org/repo/pull/5","title":"t","body":null,
                         "state":"closed","merged":true,"user":{"login":"author"},"merged_by":{"login":"merger"},"additions":3}
                        """, MediaType.APPLICATION_JSON));

        assertEquals(new GithubPullRequest("n", "https://github.com/org/repo/pull/5", "t", null, "closed", true, "author",
                        "merger"),
                client.fetch(repo("https://github.com/org/repo"), 5).orElseThrow());
        github.verify();
    }

    @ParameterizedTest
    @DisplayName("a merge without a name is still confirmed, and the name stays empty")
    @ValueSource(strings = {"", ",\"merged_by\":null", ",\"merged_by\":{}"})
    void unknownMerger_isNull(String mergedBy) {
        github.expect(requestTo(API_URL)).andRespond(withSuccess(
                "{\"html_url\":\"u\",\"state\":\"closed\",\"merged\":true,\"user\":{\"login\":\"author\"}" + mergedBy + "}",
                MediaType.APPLICATION_JSON));

        GithubPullRequest answer = client.fetch(repo("https://github.com/org/repo"), 5).orElseThrow();

        assertTrue(answer.merged());
        assertNull(answer.mergedByLogin());
    }

    @ParameterizedTest
    @ValueSource(ints = {301, 401, 403, 404, 429, 500, 503})
    void errorStatus_isNotConfirmed(int status) {
        github.expect(requestTo(API_URL)).andRespond(withStatus(HttpStatus.valueOf(status))
                .contentType(MediaType.APPLICATION_JSON).body("{\"message\":\"no\"}"));

        assertTrue(client.fetch(repo("https://github.com/org/repo"), 5).isEmpty());
        github.verify();
    }

    @Test
    void timeout_isNotConfirmed() {
        github.expect(requestTo(API_URL)).andRespond(withException(new SocketTimeoutException()));

        assertTrue(client.fetch(repo("https://github.com/org/repo"), 5).isEmpty());
        github.verify();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", "<html>", "[]", "null", "{}",
            "{\"html_url\":\"u\",\"state\":\"closed\"}",
            "{\"html_url\":\"u\",\"state\":\"closed\",\"merged\":\"true\"}",
            "{\"html_url\":\"u\",\"merged\":true}",
            "{\"state\":\"closed\",\"merged\":true}"})
    void incompleteAnswer_isNotConfirmed(String body) {
        github.expect(requestTo(API_URL)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

        assertTrue(client.fetch(repo("https://github.com/org/repo"), 5).isEmpty());
        github.verify();
    }

    @ParameterizedTest
    @DisplayName("names that could change the request path are never sent")
    @ValueSource(strings = {
            "https://github.com/org/..", "https://github.com/./repo", "https://github.com/org/repo?x=1",
            "https://github.com/org/repo#x", "https://github.com/org/re%2Fpo", "https://github.com/org/{repo}",
            "https://github.com/org/re po", "https://github.com/org"})
    void invalidName_sendsNothing(String url) {
        assertTrue(client.fetch(repo(url), 5).isEmpty());
        github.verify();
    }

    @Test
    void missingTokenOrNumber_sendsNothing() {
        assertTrue(client.fetch(new GitHubRepo("repo", "https://github.com/org/repo", null, null), 5).isEmpty());
        assertTrue(client.fetch(new GitHubRepo("repo", "https://github.com/org/repo", " ", null), 5).isEmpty());
        assertTrue(client.fetch(repo("https://github.com/org/repo"), null).isEmpty());
        github.verify();
    }

    private static GitHubRepo repo(String url) {
        return new GitHubRepo("repo", url, "made-up-token", null);
    }
}
