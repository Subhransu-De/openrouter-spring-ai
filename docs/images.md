# Images

`OpenRouterImageModel` implements Spring AI's `ImageModel`. Boot creates it when `spring.ai.model.image` is `openrouter` or unset. To get images in a chat reply instead, see [Images from a chat model](chat.md#images-from-a-chat-model).

The examples use an injected `OpenRouterImageModel imageModel`.

## Image generation

Base64 images from the Image API.

```java
ImageResponse response = imageModel.call(new ImagePrompt("a red panda wearing sunglasses"));
String base64 = response.getResult().getOutput().getB64Json();
```

## Image streaming

Previews first, then the final image.

```java
Flux<ImageResponse> events =
    imageModel.stream(new ImagePrompt("a red panda wearing sunglasses"));
events.subscribe(
    response ->
        response
            .getResults()
            .forEach(
                result -> {
                  boolean preview = OpenRouterImageGenerationMetadata.from(result).isPartial();
                }));
```

## Image to image

Start from a reference image.

```java
ImageResponse response =
    imageModel.call(
        new ImagePrompt(
            "the same sketch as a watercolour",
            OpenRouterImageOptions.builder()
                .inputReferences(List.of("https://example.com/sketch.png"))
                .build()));
```

## Image URL

A signed download link instead of base64.

```java
ImageResponse response =
    imageModel.call(
        new ImagePrompt(
            "a red panda wearing sunglasses",
            OpenRouterImageOptions.builder().responseFormat("url").build()));
String url = response.getResult().getOutput().getUrl(); // null when OpenRouter sent base64
Long expiresAt = response.getMetadata().get(OpenRouterMetadata.IMAGE_EXPIRES_AT);
```

Anyone who has the link can download the image until it expires, at most 24 hours later. OpenRouter falls back to base64 when it cannot issue a link, for example for a stream or a zero-data-retention request.

## Continue an edit

Send the image back with its edit state.

```java
Image image = response.getResult().getOutput();
OpenRouterImageGenerationMetadata metadata = OpenRouterImageGenerationMetadata.from(response.getResult());
String reference =
    image.getUrl() != null
        ? image.getUrl()
        : "data:"
            + Objects.requireNonNullElse(metadata.mediaType(), "image/png")
            + ";base64,"
            + image.getB64Json();
ImageResponse edited =
    imageModel.call(
        new ImagePrompt(
            "now at night",
            OpenRouterImageOptions.builder()
                .inputReferences(List.of(reference))
                .imageEditDetails(metadata.imageEditDetails())
                .build()));
```

`imageEditDetails()` is `null` when the provider sends no state, and `mediaType()` when it sends no media type. `markup` takes a transparent PNG overlay that marks where to edit.

## Options

Every option of `OpenRouterImageOptions`. Set it per request with the builder, or as a default under `spring.ai.openrouter.image`, in kebab case: `aspectRatio` is `aspect-ratio`. `imageEditDetails` has no property. Which values work depends on the model; `openRouterApi.endpointModels("/images")` lists them.

| Option              | What it sets                                                                                                             |
| ------------------- | ------------------------------------------------------------------------------------------------------------------------ |
| `model`             | Model id, such as `bytedance-seed/seedream-4.5`                                                                          |
| `n`                 | Largest number of images, from 1 to 10. A provider can return fewer, and some accept only 1                              |
| `width`, `height`   | Exact size in pixels. Set both. Some providers accept only `resolution` and `aspectRatio`                                |
| `resolution`        | Size tier, such as `1K`, `2K` or `4K`                                                                                    |
| `aspectRatio`       | Shape, such as `1:1` or `16:9`                                                                                           |
| `quality`           | `auto`, `low`, `medium`, `high`, `xhigh` or `max`                                                                        |
| `background`        | `auto`, `transparent` or `opaque`. `transparent` needs `png` or `webp`                                                   |
| `outputFormat`      | File type: `png`, `jpeg`, `webp`, `svg` or `gif`                                                                         |
| `outputCompression` | Compression from 0 to 100, for `jpeg` and `webp`                                                                         |
| `responseFormat`    | `b64_json`, the default, or `url` for a [download link](#image-url)                                                      |
| `frameCount`        | Number of frames of a `gif`, from 2 to 64                                                                                |
| `frameDurationMs`   | Time that each frame of a `gif` shows, from 20 to 2000 milliseconds                                                      |
| `seed`              | Seed for repeatable images, where the provider supports it                                                               |
| `inputReferences`   | Reference images as HTTP(S) or data URLs, for [image to image](#image-to-image)                                          |
| `markup`            | Transparent PNG as an HTTP(S) or data URL that marks where to edit the first reference image                             |
| `imageEditDetails`  | State of an earlier image, to [continue its edit](#continue-an-edit)                                                     |
| `providerExtraBody` | The whole `provider` object by wire name, such as `order`, `only` or `options`. Images have no typed routing preferences |
| `user`              | End-user identifier that OpenRouter uses against abuse                                                                   |
| `sessionId`         | Groups related requests in OpenRouter's logs, at most 256 characters                                                     |
| `trace`             | [Trace fields](chat.md#sessions-and-traces) for observability                                                            |

## Good to know

- As a property, `provider-extra-body` binds a list as a map keyed by index, so set a field with a list, such as `order`, in Java. YAML keeps numbers and booleans, and a properties file gives strings.
