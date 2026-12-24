package org.trackdev.api.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;
import org.trackdev.api.entity.GitHubRepo;
import org.trackdev.api.utils.GithubConstants;

import java.time.Duration;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Reads pull requests from the GitHub API, to confirm what a webhook says. Project members know
 * the webhook secret of their repository, so a signed payload is not proof of a merge.
 */
@Component
public class GithubPullRequestClient {

    private static final Logger log = LoggerFactory.getLogger(GithubPullRequestClient.class);

    // GitHub gives up on a webhook after 10 seconds, and this runs while it waits
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(3);

    /** Owner and repository names come from a URL typed by a user, so they may hold anything. */
    private static final Pattern VALID_NAME = Pattern.compile("(?!\\.\\.?$)[A-Za-z0-9._-]+");

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public GithubPullRequestClient() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(CONNECT_TIMEOUT);
        requestFactory.setReadTimeout(READ_TIMEOUT);
        this.restTemplate = new RestTemplate(requestFactory);
    }

    /** A pull request as GitHub describes it. */
    public record GithubPullRequest(String nodeId, String htmlUrl, String title, String body,
                                    String state, boolean merged, String authorLogin, String mergedByLogin) {
    }

    /**
     * Read a pull request with the repository's access token.
     *
     * @return the pull request, or empty if GitHub did not confirm it for any reason
     */
    public Optional<GithubPullRequest> fetch(GitHubRepo repo, Integer number) {
        String token = repo.getAccessToken();
        if (number == null || token == null || token.isBlank()
                || !isValidName(repo.getOwner()) || !isValidName(repo.getRepoName())) {
            log.warn("Cannot ask GitHub about PR #{} of repo {}: missing or invalid data", number, repo.getId());
            return Optional.empty();
        }

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(token);
            headers.set("Accept", "application/vnd.github+json");
            headers.set("X-GitHub-Api-Version", "2022-11-28");

            String body = restTemplate.exchange(
                    GithubConstants.getPullUrl(repo.getOwner(), repo.getRepoName(), number),
                    HttpMethod.GET, new HttpEntity<>(headers), String.class).getBody();
            return body == null ? Optional.empty() : parse(objectMapper.readTree(body));
        } catch (RestClientResponseException e) {
            log.warn("GitHub answered {} for PR #{} of {}", e.getStatusCode().value(), number, repo.getFullName());
        } catch (JsonProcessingException | RuntimeException e) {
            // Only the type: the message can include the token or the response
            log.warn("Could not read PR #{} of {} from GitHub: {}", number, repo.getFullName(),
                    e.getClass().getSimpleName());
        }
        return Optional.empty();
    }

    private static boolean isValidName(String name) {
        return name != null && VALID_NAME.matcher(name).matches();
    }

    private static Optional<GithubPullRequest> parse(JsonNode json) {
        if (!json.path("state").isTextual() || !json.path("merged").isBoolean()
                || !json.path("html_url").isTextual()) {
            return Optional.empty();
        }
        return Optional.of(new GithubPullRequest(
                json.path("node_id").textValue(),
                json.path("html_url").textValue(),
                json.path("title").textValue(),
                json.path("body").textValue(),
                json.path("state").textValue(),
                json.path("merged").booleanValue(),
                json.path("user").path("login").textValue(),
                json.path("merged_by").path("login").textValue()));
    }
}
