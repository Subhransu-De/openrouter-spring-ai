package de.subhransu.openrouter.springai.chat.mapper;

import de.subhransu.openrouter.springai.api.dto.ContentPart;
import de.subhransu.openrouter.springai.api.dto.ResponsesContent;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Objects;
import java.util.Set;
import org.springframework.ai.content.Media;

/**
 * Maps user attachments without fetching URLs or modifying caller-owned media.
 *
 * @author Subhransu De
 */
public final class MediaContentMapper {

	static final int MAX_INLINE_BYTES = 20 * 1024 * 1024;

	private static final Set<String> VIDEO_TYPES = Set.of("video/mp4", "video/mpeg", "video/mov", "video/webm");

	private MediaContentMapper() {
	}

	/**
	 * The Chat Completions content part for the media: {@code image_url}, {@code file},
	 * {@code input_audio} or {@code video_url}. The Decisions API takes the same parts.
	 * @param media the media to send
	 * @return its content part
	 */
	public static ContentPart chat(Media media) {
		String mime = media.getMimeType().toString();
		if ("image".equals(media.getMimeType().getType())) {
			return ContentPart.image(MediaUrlMapper.imageUrl(media));
		}
		if ("application/pdf".equals(mime)) {
			return new ContentPart("file", null, null, null,
					new ContentPart.FileInput(media.getName(), dataUrl(media, false)), null, null);
		}
		if ("audio/wav".equals(mime) || "audio/mpeg".equals(mime)) {
			String data = dataUrl(media, true);
			return new ContentPart("input_audio", null, null, null, null,
					new ContentPart.AudioInput(data, "audio/wav".equals(mime) ? "wav" : "mp3"), null);
		}
		if (VIDEO_TYPES.contains(mime)) {
			return new ContentPart("video_url", null, null, null, null, null,
					new ContentPart.VideoUrl(dataUrl(media, false)));
		}
		throw new IllegalArgumentException("Input media type " + mime + " is not supported; use image/*, "
				+ "application/pdf, audio/wav, audio/mpeg or one of "
				+ String.join(", ", VIDEO_TYPES.stream().sorted().toList()));
	}

	static ResponsesContent responses(Media media) {
		ContentPart part = chat(media);
		return switch (Objects.requireNonNull(part.type())) {
			case "image_url" ->
				new ResponsesContent("input_image", null, Objects.requireNonNull(part.imageUrl()).url());
			case "file" -> {
				ContentPart.FileInput file = Objects.requireNonNull(part.file());
				String data = Objects.requireNonNull(file.fileData());
				boolean inline = data.startsWith("data:");
				yield new ResponsesContent("input_file", null, null, null, file.filename(), inline ? data : null,
						inline ? null : data, null, null);
			}
			case "input_audio" ->
				new ResponsesContent("input_audio", null, null, null, null, null, null, part.inputAudio(), null);
			case "video_url" -> new ResponsesContent("input_video", null, null, null, null, null, null, null,
					Objects.requireNonNull(part.videoUrl()).url());
			default -> throw new IllegalArgumentException("Unsupported input media content type");
		};
	}

	private static String dataUrl(Media media, boolean audio) {
		String prefix = "data:" + media.getMimeType() + ";base64,";
		Object data = media.getData();
		if (data instanceof byte[] bytes) {
			checkSize(bytes.length);
			return audio ? Base64.getEncoder().encodeToString(bytes) : MediaUrlMapper.dataUrl(prefix, bytes);
		}
		String value = data.toString();
		if (value.startsWith("data:")) {
			validateInline(value, prefix);
			return audio ? value.substring(prefix.length()) : value;
		}
		if (audio) {
			throw new IllegalArgumentException(
					"Audio input requires bytes or a base64 data URL; audio URLs are unsupported");
		}
		URI uri = URI.create(value);
		if (!("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
				|| uri.getHost() == null) {
			throw new IllegalArgumentException("Media URL must be an absolute HTTP(S) URL");
		}
		return value;
	}

	private static void validateInline(String value, String prefix) {
		if (!value.startsWith(prefix)) {
			throw new IllegalArgumentException("Media data URL must use its declared MIME type and base64 encoding");
		}
		int length = value.length() - prefix.length();
		if (length > 4 * ((MAX_INLINE_BYTES + 2) / 3)) {
			throw new IllegalArgumentException("Inline media exceeds 20 MiB");
		}
		ByteBuffer decoded;
		try {
			byte[] encoded = value.getBytes(StandardCharsets.ISO_8859_1);
			int offset = prefix.length();
			int encodedLength = encoded.length - offset;
			System.arraycopy(encoded, offset, encoded, 0, encodedLength);
			decoded = Base64.getDecoder().decode(ByteBuffer.wrap(encoded, 0, encodedLength));
		}
		catch (IllegalArgumentException ex) {
			throw new IllegalArgumentException("Invalid base64 media content", ex);
		}
		checkSize(decoded.remaining());
	}

	private static void checkSize(int size) {
		if (size == 0 || size > MAX_INLINE_BYTES) {
			throw new IllegalArgumentException("Inline media must contain between 1 byte and 20 MiB");
		}
	}

}
