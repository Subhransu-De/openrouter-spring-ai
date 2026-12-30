package de.subhransu.openrouter.springai.api.dto;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * An asynchronous video, image or speech job. Poll it until the status is
 * {@code completed}, {@code failed}, {@code cancelled} or {@code expired}.
 *
 * @param id the job id
 * @param status the status, such as {@code pending}, {@code in_progress} or
 * {@code completed}
 * @param pollingUrl the URL of the job on its OpenRouter regional host
 * @param generationId the generation id, for {@code GET /generation}
 * @param urls signed download URLs of the images or videos, which anyone who has them can
 * use until they expire
 * @param url the signed download URL of the speech
 * @param expiresAt when the URLs expire, in Unix seconds
 * @param usage the usage by wire name, such as {@code cost}
 * @param error why the job failed
 * @param extensions every other field by wire name, such as {@code progress}
 * @author Subhransu De
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(Include.NON_NULL)
public record JobResponse(@Nullable String id, @Nullable String status,
		@JsonProperty("polling_url") @Nullable String pollingUrl,
		@JsonProperty("generation_id") @Nullable String generationId, @Nullable List<String> urls, @Nullable String url,
		@JsonProperty("expires_at") @Nullable Long expiresAt, @Nullable Map<String, @Nullable Object> usage,
		@Nullable String error, @JsonAnyGetter @JsonAnySetter @Nullable Map<String, @Nullable Object> extensions) {
}
