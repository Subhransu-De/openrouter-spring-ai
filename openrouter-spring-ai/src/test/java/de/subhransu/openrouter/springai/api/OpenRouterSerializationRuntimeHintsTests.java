package de.subhransu.openrouter.springai.api;

import static org.assertj.core.api.Assertions.assertThat;

import de.subhransu.openrouter.springai.api.dto.ChatCompletionChunk;
import de.subhransu.openrouter.springai.api.dto.ChatCompletionRequest;
import de.subhransu.openrouter.springai.api.dto.ChatCompletionResponse;
import de.subhransu.openrouter.springai.api.dto.ContentPart;
import de.subhransu.openrouter.springai.api.dto.DecisionsRequest;
import de.subhransu.openrouter.springai.api.dto.DecisionsResponse;
import de.subhransu.openrouter.springai.api.dto.EmbeddingInput;
import de.subhransu.openrouter.springai.api.dto.EmbeddingsRequest;
import de.subhransu.openrouter.springai.api.dto.EmbeddingsResponse;
import de.subhransu.openrouter.springai.api.dto.ImagesRequest;
import de.subhransu.openrouter.springai.api.dto.ImagesResponse;
import de.subhransu.openrouter.springai.api.dto.ImagesStreamEvent;
import de.subhransu.openrouter.springai.api.dto.ResponsesFunctionCall;
import de.subhransu.openrouter.springai.api.dto.ResponsesFunctionCallOutput;
import de.subhransu.openrouter.springai.api.dto.ResponsesInputMessage;
import de.subhransu.openrouter.springai.api.dto.ResponsesRequest;
import de.subhransu.openrouter.springai.api.dto.ResponsesResult;
import de.subhransu.openrouter.springai.api.dto.ResponsesStreamEvent;
import de.subhransu.openrouter.springai.api.dto.SpeechRequest;
import de.subhransu.openrouter.springai.api.dto.TranscriptionRequest;
import de.subhransu.openrouter.springai.api.dto.TranscriptionResponse;
import de.subhransu.openrouter.springai.errors.OpenRouterErrorResponse;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.predicate.RuntimeHintsPredicates;

@Tag("api")
@Tag("api.wire")
class OpenRouterSerializationRuntimeHintsTests {

	@Test
	void registersReflectionHintsForWireDtos() {
		RuntimeHints hints = new RuntimeHints();
		new OpenRouterSerializationRuntimeHints().registerHints(hints, getClass().getClassLoader());

		for (Class<?> dto : List.of(ChatCompletionRequest.class, ChatCompletionResponse.class,
				ChatCompletionChunk.class, ResponsesRequest.class, ResponsesResult.class, ResponsesStreamEvent.class,
				ResponsesInputMessage.class, ResponsesFunctionCall.class, ResponsesFunctionCallOutput.class,
				EmbeddingsRequest.class, EmbeddingInput.class, EmbeddingsResponse.class, ImagesRequest.class,
				ImagesResponse.class, ImagesStreamEvent.class, ContentPart.class, SpeechRequest.class,
				TranscriptionRequest.class, TranscriptionResponse.class, DecisionsRequest.class,
				DecisionsResponse.class, OpenRouterErrorResponse.class)) {
			assertThat(RuntimeHintsPredicates.reflection().onType(dto)).as("reflection hint for %s", dto.getName())
				.accepts(hints);
			for (var constructor : dto.getDeclaredConstructors()) {
				assertThat(RuntimeHintsPredicates.reflection().onConstructorInvocation(constructor))
					.as("constructor hint for %s", constructor)
					.accepts(hints);
			}
			if (dto.isRecord()) {
				for (var component : dto.getRecordComponents()) {
					assertThat(RuntimeHintsPredicates.reflection().onMethodInvocation(component.getAccessor()))
						.as("accessor hint for %s#%s", dto.getSimpleName(), component.getName())
						.accepts(hints);
				}
			}
		}
	}

}
