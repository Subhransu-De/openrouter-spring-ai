package de.subhransu.openrouter.springai.chat;

import de.subhransu.openrouter.springai.support.OptionSnapshots;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.util.Assert;

/**
 * A tool that OpenRouter runs itself, inside the request that generates the reply, such
 * as {@code openrouter:web_search}. It is not a {@code ToolCallback}: the application has
 * nothing to run, and its calls are not surfaced as tool calls.
 *
 * @param type the tool type, such as {@code openrouter:web_search},
 * {@code openrouter:web_fetch} or {@code openrouter:datetime}
 * @param parameters the tool's settings by wire name, such as {@code max_results}, or
 * {@code null} for its defaults; OpenRouter validates them
 * @author Subhransu De
 */
public record OpenRouterServerTool(String type, @Nullable Map<String, @Nullable Object> parameters) {

	public OpenRouterServerTool {
		Assert.hasText(type, "server tool type must not be empty");
		parameters = OptionSnapshots.map(parameters);
	}

	/**
	 * Creates a server tool with its default settings.
	 * @param type the tool type
	 * @return the server tool
	 */
	public static OpenRouterServerTool of(String type) {
		return new OpenRouterServerTool(type, null);
	}

}
