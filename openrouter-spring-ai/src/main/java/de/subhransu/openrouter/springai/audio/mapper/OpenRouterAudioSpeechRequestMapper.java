package de.subhransu.openrouter.springai.audio.mapper;

import de.subhransu.openrouter.springai.api.dto.ContentPart;
import de.subhransu.openrouter.springai.api.dto.SpeechRequest;
import de.subhransu.openrouter.springai.audio.OpenRouterAudioSpeechOptions;
import de.subhransu.openrouter.springai.chat.mapper.MediaContentMapper;
import de.subhransu.openrouter.springai.chat.mapper.TraceMapper;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.audio.tts.TextToSpeechPrompt;
import org.springframework.ai.chat.messages.part.MediaPart;
import org.springframework.ai.chat.messages.part.MessagePart;
import org.springframework.ai.chat.messages.part.TextPart;
import org.springframework.ai.content.Media;
import org.springframework.util.Assert;

/**
 * Maps a Spring AI speech prompt and merged options to the OpenRouter speech request.
 *
 * @author Subhransu De
 */
public final class OpenRouterAudioSpeechRequestMapper {

	public SpeechRequest map(TextToSpeechPrompt prompt, OpenRouterAudioSpeechOptions options) {
		String model = options.getModel();
		// OpenRouter has no default speech model; fail before the round trip.
		Assert.hasText(model, "Speech model must not be empty");
		String text = prompt.getInstructions().getText();
		Assert.hasText(text, "Speech text must not be empty");
		return new SpeechRequest(model, text, options.getVoice(), options.getFormat(), options.getSpeed(),
				options.getInstructions(),
				AudioProviderMapper.map(options.getProvider(), options.getProviderExtraBody(), "/audio/speech"),
				options.getUser(), options.getSessionId(), TraceMapper.map(options.getTrace()),
				inputReferences(options.getInputReferences()), null, null, null, null);
	}

	// Unlike chat, speech takes a clip as a URL.
	private static ContentPart media(Media media) {
		if ("audio".equals(media.getMimeType().getType()) && media.getData() instanceof String url
				&& !url.startsWith("data:")) {
			return new ContentPart("input_audio", null, null, null, null, new ContentPart.AudioInput(null, null, url),
					null);
		}
		return MediaContentMapper.chat(media);
	}

	private static @Nullable List<ContentPart> inputReferences(@Nullable List<MessagePart> references) {
		return references == null ? null : references.stream().map(reference -> {
			if (reference instanceof TextPart text) {
				return ContentPart.text(text.text());
			}
			if (reference instanceof MediaPart media) {
				return media(media.media());
			}
			throw new IllegalArgumentException("Speech inputReferences accept TextPart and MediaPart, but found a "
					+ reference.getClass().getSimpleName());
		}).toList();
	}

}
