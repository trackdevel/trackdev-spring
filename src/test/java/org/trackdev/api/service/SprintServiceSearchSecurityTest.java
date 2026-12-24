package org.trackdev.api.service;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.util.ReflectionTestUtils;
import org.trackdev.api.controller.exceptions.ServiceException;
import org.trackdev.api.entity.Project;
import org.trackdev.api.entity.Sprint;
import org.trackdev.api.entity.sprintchanges.SprintChange;
import org.trackdev.api.repository.SprintRepository;
import org.trackdev.api.utils.ErrorConstants;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * The sprint history filter must not reach rows outside the sprint, nor columns outside the
 * allowlist.
 */
@ExtendWith(MockitoExtension.class)
class SprintServiceSearchSecurityTest {

    private static final Long SPRINT_ID = 7L;
    private static final String USER_ID = "user-1";

    @Mock private SprintRepository sprintRepository;
    @Mock private AccessChecker accessChecker;
    @Mock private SprintChangeService sprintChangeService;

    private SprintService sprintService;

    @BeforeEach
    void setUp() {
        sprintService = new SprintService();
        ReflectionTestUtils.setField(sprintService, "repo", sprintRepository);
        ReflectionTestUtils.setField(sprintService, "accessChecker", accessChecker);
        ReflectionTestUtils.setField(sprintService, "sprintChangeService", sprintChangeService);

        Sprint sprint = new Sprint("sprint");
        sprint.setProject(new Project("project"));
        lenient().when(sprintRepository.findById(SPRINT_ID)).thenReturn(Optional.of(sprint));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "author.password:2a*",
            "author.githubInfo.github_token:ghp*",
            "author.email~a",
            "sprint.id:8",
            "id>0",
            "typeColumn:name_change or author.password:2a*",
            "( typeColumn:name_change and ( id>0 ) )"
    })
    @DisplayName("keys outside the allowlist are rejected and nothing is queried")
    void disallowedKey_isRejected(String search) {
        ServiceException ex = assertThrows(ServiceException.class,
                () -> sprintService.getSprintHistory(SPRINT_ID, USER_ID, search));

        assertEquals(ErrorConstants.UNAUTHORIZED, ex.getMessage());
        verifyNoInteractions(sprintChangeService);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "id>0 ) or ( id>0",
            "typeColumn:name_change ) or ( typeColumn:name_change",
            "or",
            "not-a-filter"
    })
    @DisplayName("unbalanced or malformed filters are rejected and nothing is queried")
    void malformedFilter_isRejected(String search) {
        assertThrows(ServiceException.class,
                () -> sprintService.getSprintHistory(SPRINT_ID, USER_ID, search));

        verifyNoInteractions(sprintChangeService);
    }

    @Test
    @DisplayName("allowed keys build a specification")
    void allowedKey_isAccepted() {
        assertNotNull(SprintService.buildAllowedSpecification("typeColumn:name_change"));
    }

    @Test
    @DisplayName("no allowed key is a path into another entity")
    void allowlist_hasNoDottedKeys() {
        assertTrue(SprintService.SPRINT_HISTORY_ALLOWED_KEYS.stream().noneMatch(k -> k.contains(".")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "typeColumn:name_change or typeColumn:status_change"})
    @DisplayName("the sprint scope is AND-ed on top of the whole caller filter")
    void scope_isAlwaysApplied(String search) {
        sprintService.getSprintHistory(SPRINT_ID, USER_ID, search);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Specification<SprintChange>> spec = ArgumentCaptor.forClass(Specification.class);
        verify(sprintChangeService).search(spec.capture());

        @SuppressWarnings("unchecked")
        Root<SprintChange> root = mock(Root.class, RETURNS_DEEP_STUBS);
        CriteriaBuilder cb = mock(CriteriaBuilder.class);
        Path<Object> sprintIdPath = root.get("sprint").get("id");
        Predicate scope = mock(Predicate.class, "scope");
        Predicate callerFilter = mock(Predicate.class, "callerFilter");
        Predicate combined = mock(Predicate.class, "combined");
        when(cb.equal(sprintIdPath, SPRINT_ID)).thenReturn(scope);
        lenient().when(cb.or(any(Predicate.class), any(Predicate.class))).thenReturn(callerFilter);
        lenient().when(cb.equal(any(), any(String.class))).thenReturn(mock(Predicate.class));
        lenient().when(cb.and(scope, callerFilter)).thenReturn(combined);

        Predicate result = spec.getValue().toPredicate(root, mock(CriteriaQuery.class), cb);

        assertSame(search.isEmpty() ? scope : combined, result);
    }
}
