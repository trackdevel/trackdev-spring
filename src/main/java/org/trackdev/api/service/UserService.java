package org.trackdev.api.service;

import org.apache.commons.lang3.RandomStringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.trackdev.api.configuration.UserType;
import org.trackdev.api.controller.exceptions.EntityNotFound;
import org.trackdev.api.controller.exceptions.SecurityException;
import org.trackdev.api.controller.exceptions.ServiceException;
import org.trackdev.api.entity.Course;
import org.trackdev.api.entity.GithubInfo;
import org.trackdev.api.entity.Project;
import org.trackdev.api.entity.Role;
import org.trackdev.api.entity.User;
import org.trackdev.api.repository.PersonalAccessTokenRepository;
import org.trackdev.api.repository.UserPushTokenRepository;
import org.trackdev.api.repository.UserRepository;
import org.trackdev.api.utils.ErrorConstants;

import java.time.ZonedDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Service
public class UserService extends BaseServiceUUID<User, UserRepository> {

    @Autowired
    private RoleService roleService;

    @Autowired
    private EmailSenderService emailSenderService;

    @Autowired
    private GithubService githubService;

    @Autowired
    private AccessChecker accessChecker;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private WorkspaceService workspaceService;

    @Autowired
    @Lazy
    private CourseService courseService;

    @Autowired
    private UserPushTokenRepository userPushTokenRepository;

    // The repository, because PersonalAccessTokenService already depends on this service
    @Autowired
    private PersonalAccessTokenRepository personalAccessTokenRepository;


    public User matchPassword(String email, String password) {
        User user = this.getByEmail(email);

        if (user == null) throw new ServiceException(ErrorConstants.LOGIN_KO);
        if (!user.getEnabled()) throw new SecurityException(ErrorConstants.USER_DISABLED);

        if (passwordEncoder.matches(password, user.getPassword()))
            return user;
        else
            throw new ServiceException(ErrorConstants.LOGIN_KO);
    }

    public boolean matchRecoveryCode(User user, String code) {
        return passwordEncoder.matches(code, user.getRecoveryCode());
    }

    @Transactional
    public User register(String username, String fullName, String email, String password, UserType userType, Long workspaceId, Long courseId) {
        try{
            checkIfExists(email);

            User user = new User(username, fullName, email, passwordEncoder.encode(password));
            user.setChangePassword(false);
            user.setEnabled(true);
            user.addRole(roleService.get(userType));
            
            // Set workspace if provided
            if (workspaceId != null) {
                user.setWorkspace(workspaceService.getWorkspace(workspaceId));
            }
            
            repo().save(user);

            // Enroll student in course if courseId is provided
            if (courseId != null && userType == UserType.STUDENT) {
                Course course = courseService.get(courseId);
                course.addStudent(user);
            }

            emailSenderService.sendRegisterEmail(fullName, email, password, "en");

            return user;
        }
        catch (Exception e) {
            throw new ServiceException(ErrorConstants.REGISTER_KO + ": " + email, e);
        }

    }

    public User get(String id) {
        Optional<User> uo = repo().findById(id);
        if (uo.isPresent())
            return uo.get();
        else
            throw new EntityNotFound(ErrorConstants.USER_MAIL_NOT_FOUND.formatted(id));
    }

    /**
     * Fetches user roles within a transaction to avoid lazy initialization issues.
     * Use this method when you need to access roles outside of a service context.
     * 
     * @param userId the user ID
     * @return list of role names
     */
    @Transactional(readOnly = true)
    public List<String> getRoles(String userId) {
        User user = get(userId);
        // Eagerly initialize the roles collection within this transaction
        return user.getRoles().stream()
                .map(role -> role.getUserType().name())
                .toList();
    }

    /**
     * Fetches user email within a transaction.
     * 
     * @param userId the user ID
     * @return user email
     */
    @Transactional(readOnly = true)
    public String getEmail(String userId) {
        User user = get(userId);
        return user.getEmail();
    }

    public User getByUsername(String username) {
        Optional<User> user = repo().findByUsername(username);
        if(user.isEmpty()) {
            throw new EntityNotFound(ErrorConstants.USER_NOT_FOUND.formatted(username));
        }
        return user.get();
    }

    /**
     * Find a user by their GitHub login (username set in GitHub).
     * Since the login field is encrypted, we need to load users and filter in memory.
     * @param githubLogin The GitHub username
     * @return The user with matching GitHub login, or null if not found
     */
    public User getByGithubLogin(String githubLogin) {
        if (githubLogin == null || githubLogin.isBlank()) {
            return null;
        }
        // Query by encrypted field won't work, so we load users with GitHub info and filter
        List<User> usersWithGithub = repo().findByGithubInfoIsNotNull();
        return usersWithGithub.stream()
                .filter(u -> u.getGithubInfo() != null && 
                             githubLogin.equalsIgnoreCase(u.getGithubInfo().getLogin()))
                .findFirst()
                .orElse(null);
    }

    /**
     * Find a user by GitHub login, falling back to system username.
     * This is useful for matching GitHub usernames to project members.
     * @param githubUsername The GitHub username to look up
     * @return The matching user, or null if not found by either method
     */
    public User findByGithubUsernameOrUsername(String githubUsername) {
        if (githubUsername == null || githubUsername.isBlank()) {
            return null;
        }
        // First try to find by GitHub login
        User user = getByGithubLogin(githubUsername);
        if (user != null) {
            return user;
        }
        // Fallback to system username
        return repo().findByUsername(githubUsername).orElse(null);
    }

    /**
     * Same as {@link #findByGithubUsernameOrUsername}, but only among the members of the given
     * projects. Use it when the username comes from outside, so it cannot name an unrelated user.
     */
    @Transactional(readOnly = true)
    public User findProjectMemberByGithubUsernameOrUsername(String githubUsername, Collection<Long> projectIds) {
        if (githubUsername == null || githubUsername.isBlank()) {
            return null;
        }
        // The GitHub login is encrypted, so members are filtered in memory
        List<User> members = repo().findMembersOfProjects(projectIds);
        return members.stream()
                .filter(u -> u.getGithubInfo() != null && githubUsername.equalsIgnoreCase(u.getGithubInfo().getLogin()))
                .findFirst()
                .or(() -> members.stream().filter(u -> githubUsername.equalsIgnoreCase(u.getUsername())).findFirst())
                .orElse(null);
    }

    public User getByEmail(String email) {
        User user = repo().findByEmail(email);
        if(user == null) {
            throw new EntityNotFound(ErrorConstants.USER_NOT_FOUND.formatted(email));
        }
        return user;
    }

    public User findByEmail(String email) {
        return repo().findByEmail(email);
    }

    public Boolean existsEmail(String email) {
        return repo().existsByEmail(email);
    }

    @Transactional
    public User save(User user) {
        return repo().save(user);
    }

    @Transactional
    public User addUserInternal(String username, String fullName, String email, String password, List<UserType> roles) {
        checkIfExists(email);

        User user = new User(username, fullName, email, password);
        user.setChangePassword(false);
        user.setEnabled(true);

        for (UserType ut: roles) {
            Role role = roleService.get(ut);
            user.addRole(role);
        }
        repo().save(user);

        return user;
    }

    private void checkIfExists(String email) {
        if (repo().existsByEmail(email))
            throw new ServiceException(ErrorConstants.USER_ALREADY_EXIST + email);
    }

    @Transactional
    public void setLastLogin(User user) {
        user.setLastLogin(ZonedDateTime.now(ZoneId.of("UTC")));
        repo.save(user);
    }

    /**
     * End every session of the user, on all devices, by rejecting the tokens issued until now.
     * Personal access tokens keep working: use {@link #revokeAllAccess} to end them too.
     */
    @Transactional
    public void revokeTokens(String userId) {
        // Same precision as the column, so the database cannot round it past a token issued next
        repo().updateTokensValidFrom(userId, ZonedDateTime.now(ZoneId.of("UTC")).truncatedTo(ChronoUnit.MILLIS));
    }

    /**
     * End every session and personal access token of the user. For password changes and disabled
     * accounts, where whoever holds an old credential must lose access.
     */
    @Transactional
    public void revokeAllAccess(String userId) {
        revokeTokens(userId);
        personalAccessTokenRepository.revokeAllByUserId(userId);
    }

    @Transactional
    public void setCurrentProject(User user, Project project) {
        user.setCurrentProject(project.getId());
        repo.save(user);
    }

    @Transactional
    public void changePassword(User user, String newpassword) {
        user.setPassword(passwordEncoder.encode(newpassword));
        revokeAllAccess(user.getId());
        user.setChangePassword(false);
        repo().save(user);
    }

    /**
     * Change password with old password verification.
     * All operations in a single transaction.
     */
    @Transactional
    public void changePasswordWithVerification(String userId, String oldPassword, String newPassword) {
        User user = get(userId);
        matchPassword(user.getEmail(), oldPassword);
        user.setPassword(passwordEncoder.encode(newPassword));
        revokeAllAccess(user.getId());
        user.setChangePassword(false);
        repo().save(user);
    }

    /**
     * Recover password with recovery code verification.
     * All operations in a single transaction.
     */
    @Transactional
    public void recoverPassword(String email, String code, String newPassword) {
        User user = findByEmail(email);
        if (user == null || !matchRecoveryCode(user, code)) {
            throw new ServiceException(ErrorConstants.RECOVERY_CODE_NOT_MATCH);
        }
        user.setPassword(passwordEncoder.encode(newPassword));
        revokeAllAccess(user.getId());
        user.setChangePassword(false);
        user.setRecoveryCode(null);
        repo().save(user);
    }

    @Transactional
    public User editMyUser(User modifier, User user, Optional<String> username, Optional<String> fullName, Optional<String> email, Optional<String> color,
                         Optional<String> capitalLetters, Optional<Boolean> changePassword,
                         Optional<String> githubToken, Optional<String> githubUsername, Optional<Boolean> enabled, Optional<String> timezone) {
        if(username != null && modifier.isUserType(UserType.ADMIN)) username.ifPresent(user::setUsername);
        if(fullName != null) fullName.ifPresent(user::setFullName);
        if(email != null) email.ifPresent(user::setEmail);
        if(color != null) color.ifPresent(user::setColor);
        if(capitalLetters != null) capitalLetters.ifPresent(user::setCapitalLetters);
        if(changePassword != null && !modifier.getId().equals(user.getId())) changePassword.ifPresent(user::setChangePassword);
        if(enabled != null && modifier.isUserType(UserType.ADMIN)) {
            enabled.ifPresent(newEnabled -> {
                user.setEnabled(newEnabled);
                if (Boolean.FALSE.equals(newEnabled)) {
                    revokeAllAccess(user.getId());
                    userPushTokenRepository.deleteByUser(user);
                }
            });
        }
        if(timezone != null) timezone.ifPresent(user::setTimezone);
        
        // Handle githubUsername - allow manual setting without token
        if(githubUsername != null && githubUsername.isPresent()) {
            String newGithubUsername = githubUsername.get();
            if (newGithubUsername.isEmpty()) {
                // Clear the github username if empty string provided
                user.setGithubName(null);
            } else {
                user.setGithubName(newGithubUsername);
            }
        }
        
        // Handle githubToken - fetches user info from GitHub API
        if(githubToken != null && githubToken.isPresent()) {
            githubToken.ifPresent(user::setGithubToken);
            ResponseEntity<GithubInfo> githubInfo = githubService.getGithubInformation(user.getGithubInfo().getGithub_token());
            if(githubInfo.getStatusCode().is2xxSuccessful()) {
                GithubInfo responseBody = githubInfo.getBody();
                if(responseBody != null) {
                    user.setGithubName(responseBody.getLogin());
                    user.setGithubAvatar(responseBody.getAvatar_url());
                    user.setGithubHtmlUrl(responseBody.getHtml_url());
                }
            }
            else if(githubInfo.getStatusCode().is4xxClientError()) {
                user.setGithubToken(ErrorConstants.GITHUB_TOKEN_INVALID);
                user.setGithubName(null);
                user.setGithubAvatar(null);
                user.setGithubHtmlUrl(null);
            }
            else {
                user.setGithubToken(ErrorConstants.API_GITHUB_KO);
                user.setGithubName(null);
                user.setGithubAvatar(null);
                user.setGithubHtmlUrl(null);
            }
        }
        repo().save(user);
        return user;
    }

    @Transactional
    public String generateRecoveryCode(User user) {
        String code = RandomStringUtils.secure().nextAlphanumeric(8);
        user.setRecoveryCode(passwordEncoder.encode(code));
        repo().save(user);
        return code;
    }

    public void cleanRecoveryCode(User user) {
        user.setRecoveryCode(null);
        repo().save(user);
    }

    /**
     * Get all users with a specific user type.
     */
    public List<User> getUsersByType(UserType userType) {
        return repo.findByRoles_UserType(userType);
    }

    /**
     * Get users in a workspace with specific roles (WORKSPACE_ADMIN and PROFESSOR only).
     */
    public List<User> getWorkspaceUsers(Long workspaceId) {
        List<UserType> allowedTypes = List.of(UserType.WORKSPACE_ADMIN, UserType.PROFESSOR);
        return repo.findByWorkspaceIdAndRolesIn(workspaceId, allowedTypes);
    }

    /**
     * Edit own user profile.
     * All operations in a single transaction.
     */
    @Transactional
    public User editMyUserById(String userId, Optional<String> username, Optional<String> fullName, Optional<String> email, Optional<String> color,
                               Optional<String> capitalLetters, Optional<Boolean> changePassword,
                               Optional<String> githubToken, Optional<String> githubUsername, Optional<Boolean> enabled, Optional<String> timezone) {
        User user = get(userId);
        return editMyUser(user, user, username, fullName, email, color, capitalLetters, changePassword, githubToken, githubUsername, enabled, timezone);
    }

    /**
     * Edit another user's profile (admin only).
     * All operations in a single transaction.
     */
    @Transactional
    public User editUserByAdmin(String adminUserId, String targetUserId, Optional<String> username, 
                                Optional<String> fullName, Optional<String> email,
                                Optional<String> color, Optional<String> capitalLetters, 
                                Optional<Boolean> changePassword, Optional<String> githubToken, 
                                Optional<String> githubUsername,
                                Optional<Boolean> enabled, Optional<String> timezone) {
        User modifier = get(adminUserId);
        accessChecker.checkIsUserAdmin(modifier);
        User user = get(targetUserId);
        return editMyUser(modifier, user, username, fullName, email, color, capitalLetters, changePassword, githubToken, githubUsername, enabled, timezone);
    }

    /**
     * Check if user is admin. Returns the result.
     * All operations in a single transaction.
     */
    @Transactional(readOnly = true)
    public boolean isUserAdmin(String userId) {
        User user = get(userId);
        return accessChecker.isUserAdmin(user);
    }

    /**
     * Delete a user after checking for dependencies.
     * A user can only be deleted if they have no:
     * - Owned subjects
     * - Reported tasks
     * - Assigned tasks
     * - Authored comments
     * - Sent course invites
     * - Owned courses
     * 
     * Users are automatically removed from:
     * - Project memberships (ManyToMany)
     * - Course enrollments (ManyToMany)
     * 
     * @param userId The ID of the user to delete
     * @throws ServiceException if user has dependencies that prevent deletion
     */
    @Transactional
    public void deleteUser(String userId) {
        User user = get(userId);
        
        // Check for owned subjects (field is subjectsOwns, not private getter)
        long ownedSubjectsCount = repo().countSubjectsOwnedByUser(userId);
        if (ownedSubjectsCount > 0) {
            throw new ServiceException(ErrorConstants.CANNOT_DELETE_USER_HAS_SUBJECTS);
        }
        
        // Check for reported tasks
        long reportedTasksCount = repo().countTasksReportedByUser(userId);
        if (reportedTasksCount > 0) {
            throw new ServiceException(ErrorConstants.CANNOT_DELETE_USER_HAS_REPORTED_TASKS);
        }
        
        // Check for assigned tasks
        long assignedTasksCount = repo().countTasksAssignedToUser(userId);
        if (assignedTasksCount > 0) {
            throw new ServiceException(ErrorConstants.CANNOT_DELETE_USER_HAS_ASSIGNED_TASKS);
        }
        
        // Check for authored comments (field is comments, final field)
        long commentsCount = repo().countCommentsAuthoredByUser(userId);
        if (commentsCount > 0) {
            throw new ServiceException(ErrorConstants.CANNOT_DELETE_USER_HAS_COMMENTS);
        }
        
        // Check for sent course invites
        long sentInvitesCount = repo().countInvitesSentByUser(userId);
        if (sentInvitesCount > 0) {
            throw new ServiceException(ErrorConstants.CANNOT_DELETE_USER_HAS_SENT_INVITES);
        }
        
        // Check for owned courses
        long ownedCoursesCount = repo().countCoursesOwnedByUser(userId);
        if (ownedCoursesCount > 0) {
            throw new ServiceException(ErrorConstants.CANNOT_DELETE_USER_HAS_OWNED_COURSES);
        }
        
        // Remove all push notification tokens for this user
        userPushTokenRepository.deleteByUser(user);

        // Remove from all project memberships (ManyToMany will handle)
        for (Project project : user.getProjects()) {
            project.getMembers().remove(user);
        }
        user.getProjects().clear();

        // Delete the user (cascade will handle GithubInfo, PointsReview)
        repo().delete(user);
    }

    @Transactional
    public User updateNotificationPreferences(String userId,
                                              Boolean notifyComments,
                                              Boolean notifyPointsReview,
                                              Boolean notifyTeamActivity) {
        User user = get(userId);
        if (notifyComments != null) {
            user.setNotifyComments(notifyComments);
        }
        if (notifyPointsReview != null) {
            user.setNotifyPointsReview(notifyPointsReview);
        }
        if (notifyTeamActivity != null) {
            user.setNotifyTeamActivity(notifyTeamActivity);
        }
        return repo().save(user);
    }

}
