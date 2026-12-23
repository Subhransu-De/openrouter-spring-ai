package de.subhransu.openrouter.springai.api.dto;

import java.util.Map;
import org.jspecify.annotations.Nullable;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;

@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(Include.NON_NULL)
public record Tool(@Nullable String type, @Nullable FunctionDefinition function,
		@Nullable Map<String, @Nullable Object> parameters) {

	/**
	 * Creates a function tool. Only a server tool has {@code parameters} beside its type.
	 */
	public Tool(@Nullable String type, @Nullable FunctionDefinition function) {
		this(type, function, null);
	}
}
