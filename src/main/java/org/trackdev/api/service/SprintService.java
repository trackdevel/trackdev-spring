package org.trackdev.api.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.trackdev.api.controller.exceptions.ServiceException;
import org.trackdev.api.utils.HtmlSanitizer;
import org.trackdev.api.configuration.UserType;
import org.trackdev.api.entity.Project;
import org.trackdev.api.entity.Sprint;
import org.trackdev.api.entity.SprintStatus;
import org.trackdev.api.entity.Task;
import org.trackdev.api.entity.User;
import org.trackdev.api.entity.sprintchanges.*;
import org.trackdev.api.model.MergePatchSprint;
import org.trackdev.api.query.CriteriaParser;
import org.trackdev.api.query.GenericSpecificationsBuilder;
import org.trackdev.api.query.SearchSpecification;
import org.trackdev.api.query.SpecSearchCriteria;
import org.trackdev.api.repository.SprintRepository;
import org.trackdev.api.utils.ErrorConstants;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.List;
import java.util.Set;

@Service
public class SprintService extends BaseServiceLong<Sprint, SprintRepository> {

    private static final Logger logger = LoggerFactory.getLogger(SprintService.class);

    /** Entity attributes a caller may filter sprint history by. Never add a dotted path here. */
    static final Set<String> SPRINT_HISTORY_ALLOWED_KEYS = Set.of("typeColumn", "changedAt");

    @Autowired
    AccessChecker accessChecker;

    @Autowired
    UserService userService;

    @Autowired
    SprintChangeService sprintChangeService;

    @Transactional
    public Sprint create(Project project, String name, ZonedDateTime startDate, ZonedDateTime endDate, String userId) {
        // Validate that end date is after start date
        if (startDate != null && endDate != null && !endDate.isAfter(startDate)) {
            throw new ServiceException(ErrorConstants.SPRINT_END_DATE_BEFORE_START);
        }
        
        User user = userService.get(userId);
        Sprint sprint = new Sprint(name);
        sprint.setStartDate(startDate);
        sprint.setEndDate(endDate);
        sprint.setProject(project);
        this.repo().save(sprint);
        return sprint;
    }

    /**
     * Edit a sprint with authorization check.
     * Only professors who own the course or admins can edit sprints.
     */
    @Transactional
    public Sprint editSprint(Long sprintId, MergePatchSprint editSprint, String userId) {
        Sprint sprint = get(sprintId);
        User user = userService.get(userId);
        // Only professors who own the course or admins can edit sprints
        accessChecker.checkCanManageProject(sprint.getProject(), userId);
        return applySprintChanges(sprint, editSprint, user);
    }

    /**
     * Internal method to edit sprint without authorization check.
     * Used for seeding and internal operations only.
     */
    @Transactional
    public Sprint editSprintInternal(Long sprintId, MergePatchSprint editSprint, String userId) {
        Sprint sprint = get(sprintId);
        User user = userService.get(userId);
        return applySprintChanges(sprint, editSprint, user);
    }

    /**
     * Apply changes to a sprint and save.
     */
    private Sprint applySprintChanges(Sprint sprint, MergePatchSprint editSprint, User user) {
        List<SprintChange> changes = new ArrayList<>();
        if(editSprint.name != null) {
            String name = editSprint.name.orElseThrow(
                    () -> new ServiceException(ErrorConstants.CAN_NOT_BE_NULL));
            HtmlSanitizer.validate(name);
            if(!name.equals(sprint.getName())) {
                sprint.setName(name);
                changes.add(new SprintNameChange(user, sprint, name));
            }
        }
        if(editSprint.startDate != null) {
            ZonedDateTime startDate = editSprint.startDate.orElseThrow(
                    () -> new ServiceException(ErrorConstants.CAN_NOT_BE_NULL));
            if(!startDate.equals(sprint.getStartDate())) {
                sprint.setStartDate(startDate);
                changes.add(new SprintStartDateChange(user, sprint, startDate));
            }
        }
        if(editSprint.endDate != null) {
            ZonedDateTime endDate = editSprint.endDate.orElseThrow(
                    () -> new ServiceException(ErrorConstants.CAN_NOT_BE_NULL));
            if(!endDate.equals(sprint.getEndDate())) {
                sprint.setEndDate(endDate);
                changes.add(new SprintEndDateChange(user, sprint, endDate));
            }
        }
        if(editSprint.status != null) {
            SprintStatus status = editSprint.status.orElseThrow(
                    () -> new ServiceException(ErrorConstants.CAN_NOT_BE_NULL));
            if(status != sprint.getStatus()) {
                sprint.setStatus(status);
                changes.add(new SprintStatusChange(user, sprint, status));
            }
        }
        repo().save(sprint);
        for (SprintChange change : changes) {
            sprintChangeService.store(change);
        }
        return sprint;
    }

    @Transactional
    public void deleteSprint(Long sprintId, String userId) {
        Sprint sprint = get(sprintId);
        // Only professors who own the course or admins can delete sprints
        accessChecker.checkCanManageProject(sprint.getProject(), userId);
        repo().delete(sprint);
    }

    /**
     * Get a sprint with authorization check.
     */
    public Sprint getSprint(Long sprintId, String userId) {
        Sprint sprint = get(sprintId);
        accessChecker.checkCanViewProject(sprint.getProject(), userId);
        return sprint;
    }

    /**
     * Lightweight access check for SSE subscriptions.
     * Uses REQUIRES_NEW to create a dedicated EntityManager and DB connection that is fully
     * released when this method returns. This prevents OSIV from holding the connection for
     * the entire SSE emitter lifetime (up to 30 minutes), which would exhaust the pool.
     */
    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void checkSprintAccess(Long sprintId, String userId) {
        Sprint sprint = get(sprintId);
        accessChecker.checkCanViewProject(sprint.getProject(), userId);
    }

    /**
     * Get sprint history with authorization check in a single transaction.
     * This ensures atomicity between the auth check and the data retrieval.
     */
    @Transactional(readOnly = true)
    public List<SprintChange> getSprintHistory(Long sprintId, String userId, String search) {
        Sprint sprint = get(sprintId);
        accessChecker.checkCanViewProject(sprint.getProject(), userId);
        
        // The sprint scope is a separate predicate, never part of the parsed text, so the
        // caller's filter can only narrow the result
        Specification<SprintChange> specification =
                (root, query, cb) -> cb.equal(root.get("sprint").get("id"), sprintId);
        if (search != null && !search.isBlank()) {
            specification = specification.and(buildAllowedSpecification(search));
        }
        return sprintChangeService.search(specification);
    }

    /**
     * Parse a caller-supplied history filter, accepting only {@link #SPRINT_HISTORY_ALLOWED_KEYS}.
     * SearchSpecification follows any entity path, so other keys could probe unrelated columns.
     */
    static Specification<SprintChange> buildAllowedSpecification(String search) {
        Deque<?> criteria;
        try {
            criteria = new CriteriaParser().parse(search);
        } catch (RuntimeException e) {
            // The parser fails with a NullPointerException on unbalanced parentheses
            throw new ServiceException(ErrorConstants.INVALID_SEARCH, e);
        }
        for (Object item : criteria) {
            if (item instanceof SpecSearchCriteria c && !SPRINT_HISTORY_ALLOWED_KEYS.contains(c.getKey())) {
                throw new ServiceException(ErrorConstants.UNAUTHORIZED);
            }
        }
        try {
            return new GenericSpecificationsBuilder<SprintChange>().build(criteria, SearchSpecification::new);
        } catch (IllegalArgumentException e) {
            throw new ServiceException(ErrorConstants.INVALID_SEARCH, e);
        }
    }


    public Collection<Sprint> getSprintsByIds(Collection<Long> sprintIds) {
        return repo.findAllById(sprintIds);
    }

    /**
     * Find all sprints created from a specific sprint pattern item.
     */
    public List<Sprint> findByPatternItemId(Long patternItemId) {
        return repo.findByPatternItemId(patternItemId);
    }

    /**
     * Find the currently active sprint for a project.
     * Active sprint = startDate <= now < endDate
     */
    public java.util.Optional<Sprint> findActiveSprintForProject(Long projectId) {
        ZonedDateTime now = ZonedDateTime.now();
        return repo.findByProjectId(projectId).stream()
            .filter(s -> s.getStartDate() != null && s.getEndDate() != null)
            .filter(s -> !s.getStartDate().isAfter(now) && s.getEndDate().isAfter(now))
            .findFirst();
    }

    /*
     * NOTE: Sprint status is now computed dynamically via Sprint.getEffectiveStatus()
     * based on startDate/endDate. No scheduled job is needed.
     *
     * The rules are:
     * 1. If manually set to CLOSED → always CLOSED (manual close sticks)
     * 2. Before startDate → DRAFT
     * 3. Between startDate and endDate → ACTIVE
     * 4. After endDate → CLOSED
     *
     * The stored status field is only used for manual overrides (e.g., force-close).
     */

    /**
     * Freeze a sprint and all its non-USER_STORY tasks (PROFESSOR only).
     */
    @Transactional
    public Sprint freezeSprint(Long sprintId, String userId) {
        Sprint sprint = get(sprintId);
        User user = userService.get(userId);

        if (!user.isUserType(UserType.PROFESSOR)) {
            throw new ServiceException(ErrorConstants.ONLY_PROFESSOR_CAN_FREEZE_SPRINT);
        }
        accessChecker.checkCanManageProject(sprint.getProject(), userId);

        sprint.setFrozen(true);
        for (Task task : sprint.getActiveTasks()) {
            if (!"USER_STORY".equals(task.getType())) {
                task.setFrozen(true);
            }
        }
        repo().save(sprint);
        return sprint;
    }

    /**
     * Unfreeze a sprint and all its non-USER_STORY tasks (PROFESSOR only).
     */
    @Transactional
    public Sprint unfreezeSprint(Long sprintId, String userId) {
        Sprint sprint = get(sprintId);
        User user = userService.get(userId);

        if (!user.isUserType(UserType.PROFESSOR)) {
            throw new ServiceException(ErrorConstants.ONLY_PROFESSOR_CAN_FREEZE_SPRINT);
        }
        accessChecker.checkCanManageProject(sprint.getProject(), userId);

        sprint.setFrozen(false);
        for (Task task : sprint.getActiveTasks()) {
            if (!"USER_STORY".equals(task.getType())) {
                task.setFrozen(false);
            }
        }
        repo().save(sprint);
        return sprint;
    }

    /**
     * Replace the sprint assignments for a single task by writing only that task's
     * rows in the join table. Avoids Hibernate's collection-rewrite strategy on
     * Sprint.activeTasks (the owning side of the @ManyToMany), which races under
     * concurrent task updates that target the same sprint.
     */
    @Transactional
    public void replaceSprintAssignmentsForTask(Long taskId, Collection<Long> sprintIds) {
        repo().clearSprintAssignmentsForTask(taskId);
        for (Long sprintId : sprintIds) {
            repo().addSprintAssignmentForTask(sprintId, taskId);
        }
    }
}
