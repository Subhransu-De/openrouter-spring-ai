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
String reference =
    image.getUrl() != null ? image.getUrl() : "data:image/png;base64," + image.getB64Json();
ImageResponse edited =
    imageModel.call(
        new ImagePrompt(
            "now at night",
            OpenRouterImageOptions.builder()
                .inputReferences(List.of(reference))
                .imageEditDetails(
                    OpenRouterImageGenerationMetadata.from(response.getResult()).imageEditDetails())
                .build()));
```

`imageEditDetails()` is `null` when the provider sends no state. `markup` takes a transparent PNG overlay that marks where to edit.

## Good to know

- `n` is an upper bound. A provider can return fewer images.
- Set provider-specific fields with `OpenRouterImageOptions.builder().providerExtraBody(Map)`. Boot properties bind lists as maps and numbers as strings.
