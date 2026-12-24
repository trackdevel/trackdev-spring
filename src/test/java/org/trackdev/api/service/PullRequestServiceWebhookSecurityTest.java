package org.trackdev.api.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.trackdev.api.controller.exceptions.EntityNotFound;
import org.trackdev.api.controller.exceptions.ServiceException;
import org.trackdev.api.entity.GithubInfo;
import org.trackdev.api.entity.Project;
import org.trackdev.api.entity.PullRequest;
import org.trackdev.api.entity.Task;
import org.trackdev.api.entity.TaskStatus;
import org.trackdev.api.entity.TaskType;
import org.trackdev.api.entity.User;
import org.trackdev.api.entity.prchanges.PullRequestChange;
import org.trackdev.api.entity.prchanges.PullRequestClosedChange;
import org.trackdev.api.entity.prchanges.PullRequestMergedChange;
import org.trackdev.api.entity.prchanges.PullRequestOpenedChange;
import org.trackdev.api.repository.PullRequestRepository;
import org.trackdev.api.repository.UserRepository;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * A webhook event only speaks for the projects whose own secret signed it.
 */
@ExtendWith(MockitoExtension.class)
class PullRequestServiceWebhookSecurityTest {

    private static final Long P1 = 1L;
    private static final Long P2 = 2L;
    private static final String PR_URL = "https://github.com/org/repo/pull/5";

    @Mock private PullRequestRepository pullRequestRepository;
    @Mock private TaskService taskService;
    @Mock private UserRepository userRepository;
    @Mock private PullRequestChangeService pullRequestChangeService;
    @Mock private ActivityService activityService;
    @Mock private FcmNotificationService fcmNotificationService;

    private PullRequestService service;
    private Task p1Task;
    private Task p2Task;
    private PullRequest pr;

    @BeforeEach
    void setUp() {
        UserService userService = new UserService();
        ReflectionTestUtils.setField(userService, "repo", userRepository);

        service = new PullRequestService();
        ReflectionTestUtils.setField(service, "repo", pullRequestRepository);
        ReflectionTestUtils.setField(service, "taskService", taskService);
        ReflectionTestUtils.setField(service, "userService", userService);
        ReflectionTestUtils.setField(service, "pullRequestChangeService", pullRequestChangeService);
        ReflectionTestUtils.setField(service, "activityService", activityService);
        ReflectionTestUtils.setField(service, "fcmNotificationService", fcmNotificationService);

        p1Task = task(P1, 10L, "p1p-1");
        p2Task = task(P2, 20L, "p2p-1");
        pr = new PullRequest(PR_URL, "node");
        pr.setState("open");
        pr.setMerged(false);

        lenient().when(taskService.findByTaskKey("p1p-1")).thenReturn(Optional.of(p1Task));
        lenient().when(taskService.findByTaskKey("p2p-1")).thenReturn(Optional.of(p2Task));
        lenient().when(pullRequestRepository.findByUrl(PR_URL)).thenReturn(Optional.of(pr));
    }

    @Test
    @DisplayName("a task of another project is not linked and looks like a missing task")
    void link_otherProjectTask_isRejected() {
        EntityNotFound foreign = assertThrows(EntityNotFound.class,
                () -> service.linkPullRequestToTask("p2p-1", pr, "opened", "sender", Set.of(P1)));
        EntityNotFound missing = assertThrows(EntityNotFound.class,
                () -> service.linkPullRequestToTask("zzz-9", pr, "opened", "sender", Set.of(P1)));

        assertTrue(p2Task.getPullRequests().isEmpty());
        assertEquals(TaskStatus.TODO, p2Task.getStatus());
        assertEquals(missing.getMessage().replace("zzz-9", "KEY"), foreign.getMessage().replace("p2p-1", "KEY"));
        verify(pullRequestRepository, never()).save(any());
    }

    @Test
    @DisplayName("a task of the signing project is linked")
    void link_sameProjectTask_isLinked() {
        service.linkPullRequestToTask("p1p-1", pr, "opened", "sender", Set.of(P1));

        assertTrue(p1Task.getPullRequests().contains(pr));
        verify(pullRequestRepository).save(pr);
    }

    @Test
    @DisplayName("a repo shared by two projects with the same secret links tasks of both")
    void link_sharedSecret_linksBothProjects() {
        service.linkPullRequestToTask("p1p-1", pr, "opened", "sender", Set.of(P1, P2));
        service.linkPullRequestToTask("p2p-1", pr, "opened", "sender", Set.of(P1, P2));

        assertTrue(p1Task.getPullRequests().contains(pr));
        assertTrue(p2Task.getPullRequests().contains(pr));
    }

    @Test
    @DisplayName("tasks of another project are not unlinked")
    void unlink_otherProjectTask_isKept() {
        p1Task.addPullRequest(pr);
        p2Task.addPullRequest(pr);

        service.unlinkRemovedTasks(PR_URL, Set.of(), Set.of(P1));

        assertFalse(p1Task.getPullRequests().contains(pr));
        assertTrue(p2Task.getPullRequests().contains(pr));
    }

    @Test
    @DisplayName("a PR linked only to another project cannot be marked as merged")
    void process_prOfOtherProject_isRejected() {
        p2Task.addPullRequest(pr);

        assertThrows(ServiceException.class, () -> process("closed", true, "sender", Set.of(P1)));

        assertFalse(pr.isMerged());
        assertEquals("open", pr.getState());
        verifyNoInteractions(pullRequestChangeService, fcmNotificationService);
    }

    @Test
    @DisplayName("a PR of the signing project is updated")
    void process_prOfSameProject_isUpdated() {
        p1Task.addPullRequest(pr);

        process("closed", true, "sender", Set.of(P1));

        assertTrue(pr.isMerged());
        verify(fcmNotificationService).notifyPrMerged(pr, p1Task, null);
    }

    @Test
    @DisplayName("actor and author resolve to project members only")
    void process_resolvesUsersAmongProjectMembers() {
        User member = user("member", "octocat");
        when(userRepository.findMembersOfProjects(Set.of(P1))).thenReturn(List.of(member));
        when(pullRequestRepository.findByUrl(PR_URL)).thenReturn(Optional.empty());

        PullRequest created = process("opened", false, "OctoCat", Set.of(P1));
        assertSame(member, created.getAuthor());

        PullRequest createdByOutsider = process("opened", false, "professor", Set.of(P1));
        assertNull(createdByOutsider.getAuthor());

        List<PullRequestChange> changes = savedChanges(2);
        assertSame(member, changes.get(0).getAuthor());
        assertNull(changes.get(1).getAuthor());
        assertEquals("professor", changes.get(1).getGithubUser());
        verify(userRepository, never()).findByUsername(anyString());
        verify(userRepository, never()).findByGithubInfoIsNotNull();
    }

    @Test
    @DisplayName("opened and merged are recorded once, so sending them again adds no entry with a name")
    void repeatedOpenedOrMerged_isRecordedOnce() {
        when(pullRequestChangeService.findByPullRequestOrderByChangedAtDesc(pr)).thenReturn(List.of(
                new PullRequestMergedChange(null, pr, "merger", "merger"),
                new PullRequestOpenedChange(null, pr, "author", "title", 5, "org/repo")));

        process("opened", false, "author", Set.of(P1));
        process("closed", true, "merger", Set.of(P1));

        verify(pullRequestChangeService, never()).save(any());
    }

    @Test
    @DisplayName("being opened or closed before does not hide the merge")
    void firstMerge_isRecordedWithItsMerger() {
        when(pullRequestChangeService.findByPullRequestOrderByChangedAtDesc(pr)).thenReturn(List.of(
                new PullRequestClosedChange(null, pr, null, false, null),
                new PullRequestOpenedChange(null, pr, "author", "title", 5, "org/repo")));

        process("closed", true, "merger", Set.of(P1));

        PullRequestMergedChange change = assertInstanceOf(PullRequestMergedChange.class, savedChanges(1).get(0));
        assertEquals("merger", change.getMergedBy());
        assertEquals("merger", change.getGithubUser());
    }

    @ParameterizedTest
    @DisplayName("other events are recorded every time, without a name")
    @ValueSource(strings = {"synchronize", "edited", "reopened", "closed"})
    void otherEvents_areRecordedWithoutName(String action) {
        process(action, false, null, Set.of(P1));
        process(action, false, null, Set.of(P1));

        for (PullRequestChange change : savedChanges(2)) {
            assertNull(change.getAuthor());
            assertNull(change.getGithubUser());
        }
    }

    private List<PullRequestChange> savedChanges(int count) {
        ArgumentCaptor<PullRequestChange> changes = ArgumentCaptor.forClass(PullRequestChange.class);
        verify(pullRequestChangeService, times(count)).save(changes.capture());
        return changes.getAllValues();
    }

    private PullRequest process(String action, boolean merged, String login, Set<Long> projectIds) {
        return service.processWebhookEvent(PR_URL, "node", 5, "title", "body", merged ? "closed" : "open",
                merged, "org/repo", login, action, login, projectIds);
    }

    private static Task task(Long projectId, Long id, String key) {
        Project project = new Project("project " + projectId);
        ReflectionTestUtils.setField(project, "id", projectId);
        Task task = new Task();
        ReflectionTestUtils.setField(task, "id", id);
        ReflectionTestUtils.setField(task, "status", TaskStatus.TODO);
        task.setType(TaskType.TASK);
        task.setTaskKey(key);
        task.setProject(project);
        return task;
    }

    private static User user(String username, String githubLogin) {
        User user = new User(username, "Full Name", username + "@test.invalid", "hash");
        GithubInfo info = new GithubInfo();
        info.setLogin(githubLogin);
        ReflectionTestUtils.setField(user, "githubInfo", info);
        return user;
    }
}
