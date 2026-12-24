package org.trackdev.api.utils;

/**
 * Error message keys for i18n support.
 * All values are message keys that will be resolved using MessageSource.
 */
public final class ErrorConstants {

    // User errors
    public static final String USER_MAIL_NOT_FOUND = "error.user.mail.not.found";
    public static final String USER_NOT_FOUND = "error.user.not.found";
    public static final String USER_ALREADY_EXIST = "error.user.already.exists";
    public static final String LOGIN_KO = "error.login.failed";
    public static final String USER_DISABLED = "error.user.disabled";
    public static final String REGISTER_KO = "error.register.failed";
    public static final String RECOVERY_CODE_NOT_MATCH = "error.recovery.code.invalid";
    public static final String USER_SHOULD_NOT_LOGEDIN = "error.user.should.not.be.logged.in";
    public static final String USER_NOT_LOGGED_IN = "error.user.not.logged.in";
    public static final String UNKNOWN_ROLE = "error.role.unknown";
    
    // Validation errors
    public static final String INVALID_PRJ_NAME_LENGTH = "error.project.name.length";
    public static final String INVALID_COURSE_START_YEAR = "error.course.year.invalid";
    public static final String INVALID_PRJ_QUALIFICATION = "error.project.qualification.invalid";
    public static final String INVALID_SPRINT_NAME_LENGTH = "error.sprint.name.length";
    public static final String INVALID_SUBJECT_NAME_LENGTH = "error.subject.name.length";
    public static final String INVALID_SUBJECT_ACRONYM_LENGTH = "error.subject.acronym.length";
    public static final String INVALID_TASK_NAME_LENGTH = "error.task.name.length";
    public static final String PASSWORD_MINIUM_LENGTH = "error.password.min.length";
    public static final String INVALID_MAIL_FORMAT = "error.email.format.invalid";
    public static final String INVALID_MAIL_SIZE = "error.email.size.invalid";
    public static final String INVALID_USERNAME_SIZE = "error.username.size.invalid";
    public static final String INVALID_USERNAME_FORMAT = "error.username.format.invalid";
    public static final String INVALID_FULL_NAME_SIZE = "error.fullname.size.invalid";
    public static final String INVALID_PASSWORD_FORMAT = "error.password.format.invalid";
    
    // Authorization errors
    public static final String UNAUTHORIZED = "error.unauthorized";
    
    // Task errors
    public static final String TASK_ALREADY_REVIEWED = "error.task.already.reviewed";
    public static final String ONLY_ASSIGNEE_CAN_CREATE_SUBTASK = "error.task.subtask.only.assignee";
    public static final String ONLY_ASSIGNEE_CAN_MODIFY_STATUS = "error.task.status.only.assignee";
    public static final String ONLY_ASSIGNEE_CAN_EDIT_TASK = "error.task.edit.only.assignee";
    public static final String TASK_ALREADY_ASSIGNED = "error.task.already.assigned";
    public static final String ONLY_PROFESSOR_CAN_CHANGE_ASSIGNEE = "error.task.assignee.professor.only";
    public static final String ONLY_PROFESSOR_CAN_CHANGE_REPORTER = "error.task.reporter.professor.only";
    public static final String ONLY_USER_STORY_CAN_HAVE_SUBTASKS = "error.task.subtasks.user.story.only";
    public static final String USER_STORY_CANNOT_BE_DONE_WITH_PENDING_SUBTASKS = "error.task.user.story.pending.subtasks";
    public static final String USER_STORY_STATUS_NOT_EDITABLE = "error.task.user.story.status.not.editable";
    public static final String TASK_CANNOT_BE_DONE_WITHOUT_ESTIMATION = "error.task.done.requires.estimation";
    public static final String TASK_CANNOT_BE_DONE_WITHOUT_MERGED_PR = "error.task.done.requires.merged.pr";
    public static final String TASK_CANNOT_BE_DONE_WITH_OPEN_PRS = "error.task.done.has.open.prs";
    public static final String TASK_CANNOT_VERIFY_WITHOUT_PULL_REQUEST = "error.task.verify.requires.pr";
    public static final String USER_STORY_WITH_CHILDREN_CANNOT_CHANGE_TYPE = "error.task.user.story.has.children";
    public static final String USER_STORY_ESTIMATION_IS_CALCULATED = "error.task.user.story.estimation.auto";
    public static final String ESTIMATION_ONLY_IN_VERIFY_OR_DONE = "error.task.estimation.verify.or.done";
    public static final String SUBTASK_MUST_BE_TASK_OR_BUG = "error.task.subtask.type.invalid";
    public static final String TASK_IS_FROZEN = "error.task.frozen";
    public static final String ONLY_PROFESSOR_CAN_FREEZE_TASK = "error.task.freeze.professor.only";
    public static final String TASK_STATUS_CHANGE_IN_FUTURE_SPRINT = "error.task.status.future.sprint";
    public static final String INVALID_STATUS_TRANSITION = "error.task.invalid.status.transition";
    public static final String TASK_CANNOT_BE_DONE_GENERIC = "error.task.done.generic";
    public static final String BUG_CANNOT_CHANGE_TYPE = "error.task.bug.cannot.change.type";
    public static final String USER_STORY_CANNOT_CHANGE_TYPE = "error.task.user.story.cannot.change.type";
    public static final String USER_STORY_HAS_SUBTASKS_CANNOT_DELETE = "error.task.user.story.has.subtasks.delete";
    public static final String USER_STORY_SUBTASKS_NOT_TODO_CANNOT_DELETE = "error.task.user.story.subtasks.not.todo.delete";
    public static final String TASK_STATUS_CANNOT_DELETE = "error.task.status.cannot.delete";
    public static final String USER_STORY_SUBTASKS_NOT_ASSIGNED_CANNOT_DELETE = "error.task.user.story.subtasks.not.assigned.delete";
    public static final String TASK_SELF_LINK = "error.task.self.link";
    public static final String TASK_ALREADY_LINKED = "error.task.already.linked";
    public static final String CANNOT_MANAGE_LINKS = "error.task.links.permission";
    
    // Project errors
    public static final String PRJ_WITHOUT_MEMBERS = "error.project.no.members";
    public static final String PRJ_WITHOUT_QUALIFICATION = "error.project.no.qualification";
    public static final String USER_NOT_PRJ_MEMBER = "error.project.not.member";
    public static final String CANNOT_GENERATE_UNIQUE_SLUG = "error.project.slug.generation.failed";
    public static final String CANNOT_REMOVE_MEMBER_HAS_ASSIGNED_TASKS = "error.project.member.has.tasks";
    public static final String PROJECT_IS_FROZEN = "error.project.frozen";
    public static final String PROJECT_HAS_TASKS = "error.project.has.tasks";
    
    // Subject errors
    public static final String SUBJECT_NOT_EXIST = "error.subject.not.found";
    public static final String SUBJECT_HAS_COURSES = "error.subject.has.courses";
    
    // Entity errors
    public static final String CAN_NOT_BE_NULL = "error.field.null";
    public static final String ENTITY_NOT_EXIST = "error.entity.not.found";
    
    // GitHub errors
    public static final String GITHUB_TOKEN_INVALID = "error.github.token.invalid";
    public static final String API_GITHUB_KO = "error.github.api.failed";
    public static final String GITHUB_REPO_ALREADY_EXISTS = "error.github.repo.exists";
    public static final String GITHUB_REPO_NOT_FOUND = "error.github.repo.not.found";
    public static final String GITHUB_REPO_ACCESS_DENIED = "error.github.repo.access.denied";
    public static final String GITHUB_WEBHOOK_CREATE_FAILED = "error.github.webhook.create.failed";
    public static final String GITHUB_WEBHOOK_DELETE_FAILED = "error.github.webhook.delete.failed";
    public static final String INVALID_GITHUB_URL = "error.github.url.invalid";
    
    // Course errors
    public static final String COURSE_ALREADY_EXISTS = "error.course.already.exists";
    
    // Sprint errors
    public static final String SPRINT_NOT_IN_PROJECT = "error.sprint.not.in.project";
    public static final String USER_STORY_CANNOT_BE_ASSIGNED_TO_SPRINT = "error.sprint.user.story.assignment";
    public static final String TASK_CAN_ONLY_BE_IN_ONE_SPRINT = "error.sprint.task.one.sprint";
    public static final String CANNOT_REASSIGN_DONE_TASK = "error.sprint.done.task.reassign";
    public static final String SPRINT_NOT_ACTIVE_OR_FUTURE = "error.sprint.not.active.or.future";
    public static final String SPRINT_END_DATE_BEFORE_START = "error.sprint.end.before.start";
    public static final String SPRINT_PATTERN_ALREADY_APPLIED = "error.sprint.pattern.already.applied";
    public static final String SPRINT_PATTERN_NOT_IN_COURSE = "error.sprint.pattern.not.in.course";
    public static final String ONLY_PROFESSOR_CAN_FREEZE_SPRINT = "error.sprint.freeze.professor.only";
    
    // Workspace errors
    public static final String WORKSPACE_NOT_EXIST = "error.workspace.not.found";
    public static final String INVALID_WORKSPACE_NAME_LENGTH = "error.workspace.name.length";
    public static final String WORKSPACE_ADMIN_CANNOT_CREATE_USER_TYPE = "error.workspace.admin.user.type";
    public static final String WORKSPACE_ADMIN_CAN_ONLY_CREATE_PROFESSOR = "error.workspace.admin.professor.only";
    public static final String WORKSPACE_REQUIRED = "error.workspace.required";
    
    // Admin user creation errors
    public static final String ADMIN_CAN_ONLY_CREATE_ADMIN_OR_WORKSPACE_ADMIN = "error.admin.create.user.type";
    
    // Professor user creation errors
    public static final String PROFESSOR_CAN_ONLY_CREATE_STUDENTS = "error.professor.create.students.only";
    public static final String COURSE_REQUIRED = "error.course.required";
    
    // Course invite errors
    public static final String INVITE_NOT_FOUND = "error.invite.not.found";
    public static final String INVITE_ALREADY_USED = "error.invite.already.used";
    public static final String INVITE_EXPIRED = "error.invite.expired";
    public static final String INVITE_CANCELLED = "error.invite.cancelled";
    public static final String INVITE_CANNOT_CANCEL = "error.invite.cannot.cancel";
    public static final String STUDENT_NOT_ENROLLED = "error.student.not.enrolled";
    public static final String STUDENT_ALREADY_ENROLLED = "error.student.already.enrolled";
    
    // Profile validation errors
    public static final String PROFILE_ALREADY_APPLIED = "error.profile.already.applied";
    public static final String PROFILE_NOT_IN_COURSE = "error.profile.not.in.course";
    
    // User deletion errors
    public static final String CANNOT_DELETE_USER_HAS_SUBJECTS = "error.user.delete.has.subjects";
    public static final String CANNOT_DELETE_USER_HAS_REPORTED_TASKS = "error.user.delete.has.reported.tasks";
    public static final String CANNOT_DELETE_USER_HAS_ASSIGNED_TASKS = "error.user.delete.has.assigned.tasks";
    public static final String CANNOT_DELETE_USER_HAS_COMMENTS = "error.user.delete.has.comments";
    public static final String CANNOT_DELETE_USER_HAS_SENT_INVITES = "error.user.delete.has.invites";
    public static final String CANNOT_DELETE_USER_HAS_OWNED_COURSES = "error.user.delete.has.courses";
    public static final String CANNOT_MANAGE_SELF = "error.user.manage.self";
    
    // Password reset errors
    public static final String INVALID_RESET_TOKEN = "error.password.reset.token.invalid";
    public static final String EXPIRED_RESET_TOKEN = "error.password.reset.token.expired";
    
    // Profile errors
    public static final String PROFILE_NOT_EXIST = "error.profile.not.found";
    public static final String PROFILE_NAME_ALREADY_EXISTS = "error.profile.name.exists";
    public static final String INVALID_PROFILE_NAME_LENGTH = "error.profile.name.length";
    public static final String PROFILE_ENUM_NAME_ALREADY_EXISTS = "error.profile.enum.name.exists";
    public static final String PROFILE_ATTRIBUTE_NAME_ALREADY_EXISTS = "error.profile.attribute.name.exists";
    public static final String PROFILE_ENUM_REF_NOT_FOUND = "error.profile.enum.ref.not.found";
    public static final String PROFILE_ENUM_REF_REQUIRED = "error.profile.enum.ref.required";
    public static final String PROFILE_ENUM_VALUE_NO_SPACES = "error.profile.enum.value.no.spaces";
    public static final String PROFILE_ATTRIBUTE_IMMUTABLE_TYPE = "error.profile.attribute.immutable.type";
    public static final String PROFILE_ATTRIBUTE_IMMUTABLE_TARGET = "error.profile.attribute.immutable.target";
    public static final String PROFILE_ATTRIBUTE_IMMUTABLE_APPLIED_BY = "error.profile.attribute.immutable.applied.by";
    public static final String PROFILE_ATTRIBUTE_IMMUTABLE_ENUM_REF = "error.profile.attribute.immutable.enum.ref";
    public static final String PROFILE_ATTRIBUTE_IMMUTABLE_ENUM_REF_2 = "error.profile.attribute.immutable.enum.ref.2";
    public static final String PROFILE_ENUM_PAIR_REQUIRES_TWO_ENUMS = "error.profile.attribute.enum.pair.requires.two.enums";
    public static final String PROFILE_ENUM_PAIR_DISTINCT_REQUIRED = "error.profile.attribute.enum.pair.distinct.required";
    public static final String PROFILE_ENUM_PAIR_INVALID_TARGET = "error.profile.attribute.enum.pair.invalid.target";
    public static final String ATTRIBUTE_ENUM_PAIR_VALUE_INVALID = "error.attribute.enum.pair.value.invalid";
    public static final String ATTRIBUTE_VALUE_BELOW_MIN = "error.attribute.value.below.min";
    public static final String ATTRIBUTE_VALUE_ABOVE_MAX = "error.attribute.value.above.max";
    public static final String LIST_ATTRIBUTE_MUST_TARGET_STUDENT = "error.profile.attribute.list.must.target.student";
    public static final String LIST_ATTRIBUTE_MUST_TARGET_STUDENT_OR_PR = "error.profile.attribute.list.must.target.student.or.pr";
    public static final String LIST_ATTRIBUTE_INVALID_ENUM_VALUE = "error.profile.attribute.list.invalid.enum.value";
    public static final String LIST_ATTRIBUTE_ENUM_VALUE_NOT_ALLOWED = "error.profile.attribute.list.enum.value.not.allowed";
    public static final String ATTRIBUTE_NOT_LIST_TYPE = "error.attribute.not.list.type";
    public static final String PROFILE_ENUM_VALUE_IN_USE = "error.profile.enum.value.in.use";

    // Backlog movement rules
    public static final String TASK_BEGUN_CANNOT_MOVE_TO_BACKLOG = "error.task.begun.cannot.move.to.backlog";
    public static final String USER_STORY_SUBTASKS_NOT_TODO = "error.userstory.subtasks.not.todo";
    public static final String SUBTASK_CANNOT_MOVE_TO_BACKLOG = "error.subtask.cannot.move.to.backlog";
    
    // Comment errors
    public static final String COMMENT_NOT_FOUND = "error.comment.not.found";
    public static final String CANNOT_EDIT_OTHERS_COMMENT = "error.comment.edit.not.author";
    public static final String CANNOT_DELETE_COMMENT = "error.comment.delete.not.allowed";

    // Discord errors
    public static final String DISCORD_OAUTH_FAILED = "error.discord.oauth.failed";
    public static final String DISCORD_ALREADY_LINKED = "error.discord.already.linked";
    public static final String DISCORD_NOT_LINKED = "error.discord.not.linked";
    public static final String DISCORD_GUILD_JOIN_FAILED = "error.discord.guild.join.failed";
    public static final String DISCORD_NICKNAME_UPDATE_FAILED = "error.discord.nickname.update.failed";
    public static final String DISCORD_ROLE_ASSIGN_FAILED = "error.discord.role.assign.failed";
    public static final String DISCORD_KICK_FAILED = "error.discord.kick.failed";
    
    // Points Review Conversation errors
    public static final String POINTS_REVIEW_TASK_NOT_DONE = "error.points.review.task.not.done";
    public static final String POINTS_REVIEW_ALREADY_EXISTS = "error.points.review.already.exists";
    public static final String POINTS_REVIEW_ASSIGNEE_CANNOT_ACCESS = "error.points.review.assignee.forbidden";
    public static final String POINTS_REVIEW_NOT_FOUND = "error.points.review.not.found";
    public static final String POINTS_REVIEW_MESSAGE_NOT_FOUND = "error.points.review.message.not.found";
    public static final String POINTS_REVIEW_EDIT_TIME_EXPIRED = "error.points.review.edit.time.expired";
    public static final String POINTS_REVIEW_CANNOT_ADD_ASSIGNEE = "error.points.review.cannot.add.assignee";
    public static final String POINTS_REVIEW_PARTICIPANT_ALREADY_ADDED = "error.points.review.participant.exists";

    // PAT errors
    public static final String PAT_EXPIRATION_IN_PAST = "error.pat.expiration.past";
    public static final String PAT_ALREADY_REVOKED = "error.pat.already.revoked";

    // Input validation errors
    public static final String INPUT_CONTAINS_HTML = "error.input.contains.html";
    public static final String INVALID_SEARCH = "error.search.invalid";

    public static final String EMPTY = "";
}
