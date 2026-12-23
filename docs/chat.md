# Chat

`OpenRouterChatModel` implements Spring AI's `ChatModel`, with streaming. Boot creates it when `spring.ai.model.chat` is `openrouter` or unset, and `ChatClient` uses it.

The examples use an injected `ChatClient chatClient`. [Getting started](getting-started.md#chat-client) shows how to build it.

## Text

### Text generation

One blocking call.

```java
String answer = chatClient.prompt().user("Say hello.").call().content();
```

### Streaming

Text arrives as server-sent events.

```java
Flux<String> tokens = chatClient.prompt().user("Tell a short story.").stream().content();
```

Chunks follow Spring AI's streaming contract for message parts: every chunk carries the response id, and reasoning, text and tool-call argument deltas are partial parts with a part index. Spring AI's `MessageAggregator` rebuilds the message that `call()` returns. A partial `ToolCallPart` only shows a call while the model writes it; it is not a tool call, and the complete call follows once, at the same index. In Chat Completions mode streamed media stays on its chunk, as in Spring AI's OpenAI model, so it is not aggregated: a message aggregated from a stream with generated media has no media and replays without it, while the message `call()` returns replays it. In Responses mode a generated image is a complete part at its output index and aggregates with the rest. The chunks are grouped by the id of the stream's first event. When that event is not `response.created`, they are grouped under a generated id, and the aggregated message has that id even if `response.created` arrives later; the native response id is not used to correlate the chunks.

A chunk's message metadata, and the refusal in its generation metadata, hold only that chunk's OpenRouter values: its logprobs, refusal text, annotations and extensions. The chunk that finishes a choice, and in Responses mode the event that finishes an item or the response, holds everything received so far. Spring AI's `MessageAggregator` keeps the last value of each key, so the aggregated message has them all.

### Per-request options

Unset fields keep the defaults.

```java
String answer =
    chatClient
        .prompt()
        .user("Say hello.")
        .options(OpenRouterChatOptions.builder().temperature(0.0).maxCompletionTokens(200))
        .call()
        .content();
```

### Structured output

Typed records from a JSON schema.

```java
record Answer(String answer) {}

Answer answer =
    chatClient
        .prompt()
        .user("What is the capital of Norway?")
        .options(
            OpenRouterChatOptions.builder()
                .responseFormat(
                    OpenRouterResponseFormat.jsonSchema(
                        """
                        {"type":"object",
                         "properties":{"answer":{"type":"string"}},
                         "required":["answer"],
                         "additionalProperties":false}\
                        """)))
        .call()
        .entity(Answer.class);
```

Chat Completions also takes `OpenRouterResponseFormat.grammar(...)` and `python()`, for providers that support them.

### Reasoning

Reasoning is a `ReasoningPart` of the assistant message, in order with the text and tool calls.

```java
ChatResponse response =
    chatClient
        .prompt()
        .user("Plan a three-step migration.")
        .options(
            OpenRouterChatOptions.builder()
                .reasoning(
                    OpenRouterReasoningOptions.builder()
                        .effort(OpenRouterReasoningEffort.MEDIUM)
                        .build()))
        .call()
        .chatResponse();
String thinking =
    response.getResult().getOutput().getReasoning().stream()
        .map(part -> part.text() != null ? part.text() : part.summary())
        .filter(Objects::nonNull)
        .collect(Collectors.joining());
```

The builder also has `summary` for the detail of a summary, `mode` for models with a `pro` mode, and `context` for the turns whose reasoning the model sees again.

Responses reasoning models often return only a summary, so the example falls back to `summary()` when a part has no text, as `OpenRouterMetadata.reasoning(...)` did.

The part's payload holds what the provider needs on the next turn: the `reasoning_details` in Chat Completions mode, signatures and encrypted entries included, or the reasoning output item in Responses mode. Send the assistant message back as it is, for example through Spring AI session memory, and the library replays the reasoning unchanged, which Anthropic and Gemini models need for tool loops.

- Reasoning that another provider signed is not replayed, as in Spring AI's OpenAI models. In Chat Completions mode, unsigned reasoning text from anywhere is sent as `reasoning`. Responses mode only replays reasoning that it produced.
- A message without reasoning parts, such as one stored by 0.3.0, replays the `openrouter.reasoning*` and `openrouter.responses.*` metadata keys. Those keys are still written in 0.4.0, but are deprecated.
- A refusal comes with an ordinary `stop` finish reason, so the library reports its finish reason category as `FILTERED`.

## Tools

### Tool calling

Spring AI runs the tool loop.

```java
class Weather {

  @Tool(description = "Current temperature in a city")
  String temperature(String city) {
    return "21 C in " + city;
  }
}

String answer =
    chatClient.prompt().user("How warm is it in Oslo?").tools(new Weather()).call().content();
```

### Strict tools

Checks each tool schema before the request.

```java
String answer =
    chatClient
        .prompt()
        .user("How warm is it in Oslo?")
        .tools(new Weather())
        .options(OpenRouterChatOptions.builder().toolStrict(true))
        .call()
        .content();
```

### Server tools

Tools that OpenRouter runs itself, such as [web search](https://openrouter.ai/docs/guides/features/server-tools/web-search). They work in both request modes and next to your own tools.

```java
String answer =
    chatClient
        .prompt()
        .user("What did Norway announce today?")
        .options(
            OpenRouterChatOptions.builder()
                .serverTools(
                    List.of(
                        new OpenRouterServerTool("openrouter:web_search", Map.of("max_results", 3)),
                        OpenRouterServerTool.of("openrouter:datetime"))))
        .call()
        .content();
```

The parameters are the tool's own settings by wire name. As properties they follow the same rules as [extra request fields](#extra-request-fields), so set a list in Java. OpenRouter charges for some server tools on top of the tokens. To force one in Chat Completions, set `toolChoice(Map.of("type", "openrouter:web_search"))`.

## Request mode and sampling

### Responses mode (experimental)

Sends to the /responses endpoint.

```java
String answer =
    chatClient
        .prompt()
        .user("Say hello.")
        .options(OpenRouterChatOptions.builder().requestMode(OpenRouterRequestMode.RESPONSES))
        .call()
        .content();
```

Each output item becomes one part, in order, and carries the item, so an assistant message replays its reasoning, messages and calls verbatim. Server-side items such as a web search call are kept as an `UnknownPart` and replayed too. A text or tool call part whose value you change replays its item with the new value, so the item keeps its id, where 0.3.0 rejected the edited message as a stale output snapshot. Parts without an item are rebuilt, in part order. Generated images are left out, as in Spring AI's OpenAI model; a message stored by 0.3.0 that holds both reasoning and an image is still rejected.

### Log probabilities

Each token's log probability and its alternatives.

```java
ChatResponse response =
    chatClient
        .prompt()
        .user("Answer yes or no.")
        .options(OpenRouterChatOptions.builder().logprobs(true).topLogprobs(3))
        .call()
        .chatResponse();
List<OpenRouterLogprobs.Token> tokens =
    OpenRouterLogprobs.from(response.getResult().getOutput())
        .map(OpenRouterLogprobs::content)
        .orElse(List.of()); // empty when the provider sent none
```

A streamed chunk holds only its own tokens; read all of them from the message Spring AI's `MessageAggregator` builds.

### Predicted output

Faster edits when most of the answer is known.

```java
String code = "int count = 0;\ncount++;\n";
String edited =
    chatClient
        .prompt()
        .user("Rename the variable count to total:\n" + code)
        .options(OpenRouterChatOptions.builder().prediction(code))
        .call()
        .content();
```

## Routing

### Model fallbacks

Tried in order when one fails.

```java
String answer =
    chatClient
        .prompt()
        .user("Summarize this ticket.")
        .options(OpenRouterChatOptions.builder().models(List.of("openai/gpt-oss-20b")))
        .call()
        .content();
```

### Provider routing

Pick, order and sort providers.

```java
String answer =
    chatClient
        .prompt()
        .user("Say hello.")
        .options(
            OpenRouterChatOptions.builder()
                .provider(
                    OpenRouterProviderPreferences.builder()
                        .sort(OpenRouterProviderSort.THROUGHPUT)
                        .build()))
        .call()
        .content();
```

### Service tier

Trade speed for price.

```java
String answer =
    chatClient
        .prompt()
        .user("Say hello.")
        .options(OpenRouterChatOptions.builder().serviceTier(OpenRouterServiceTier.FLEX))
        .call()
        .content();
```

### Sessions and traces

Keep a conversation on one provider.

```java
String answer =
    chatClient
        .prompt()
        .user(question)
        .options(
            OpenRouterChatOptions.builder()
                .sessionId(conversationId)
                .trace(OpenRouterTrace.builder().traceId(runId).build()))
        .call()
        .content();
```

`sessionId` only groups requests at OpenRouter. To keep the history, use Spring AI's [session memory](https://docs.spring.io/spring-ai/reference/api/session.html) from `spring-ai-session-advisor`. It stores the message parts, so reasoning replays on the next turn.

```java
ChatClient chatClient =
    ChatClient.builder(chatModel)
        .defaultAdvisors(SessionAdvisors.builder(sessionService).build())
        .build();
String answer =
    chatClient
        .prompt()
        .user(question)
        .advisors(SessionAdvisors.session(conversationId))
        .call()
        .content();
```

### Attribution headers

Your app on OpenRouter rankings.

```yaml
spring:
  ai:
    openrouter:
      app:
        http-referer: https://example.com
        title: Example app
```

### Custom headers

HTTP headers for chat requests, in both request modes, in calls and streams.

```yaml
spring:
  ai:
    openrouter:
      chat:
        custom-headers:
          X-Tenant: acme
```

```java
String answer = chatClient.prompt().user(question)
    .options(OpenRouterChatOptions.builder().customHeaders(Map.of("X-Request-Tag", runId)))
    .call()
    .content();
```

Request headers are merged into the default headers by name, ignoring case, and a request value replaces a default value. The headers that the client sets itself are rejected: `Authorization`, `Content-Type`, `Accept`, `HTTP-Referer`, `X-OpenRouter-Title`, its alias `X-Title`, and `X-OpenRouter-Categories`. Set the key and the attribution on the client instead. A name must be an HTTP token, and a value must be visible ASCII with spaces or tabs only between characters, so a value copied with a trailing newline fails when the options are built. When two property sources spell a name in different cases, the higher-priority source wins. HTTP error details redact the request's header values of eight or more characters, in case a gateway echoes them. The embedding, image and audio models take no custom headers; for headers on every request, use an `OpenRouterRestClientCustomizer` and an `OpenRouterWebClientCustomizer` (see [HTTP customization](production.md#http-customization)).

## Inputs

### Image input

Needs a model that reads images.

```java
UserMessage message =
    UserMessage.builder()
        .text("What is in this image?")
        .media(
            Media.builder()
                .mimeType(MimeTypeUtils.IMAGE_PNG)
                .data(URI.create("https://example.com/cat.png"))
                .build())
        .build();
String answer =
    chatClient
        .prompt()
        .messages(message)
        .options(OpenRouterChatOptions.builder().model("google/gemini-2.5-flash"))
        .call()
        .content();
```

### PDF input

A URL, bytes or a data URL.

```java
UserMessage message =
    UserMessage.builder()
        .text("Summarize the attached document.")
        .media(
            Media.builder()
                .mimeType(MimeTypeUtils.parseMimeType("application/pdf"))
                .data(URI.create("https://example.com/report.pdf"))
                .build())
        .build();
String summary =
    chatClient
        .prompt()
        .messages(message)
        .options(OpenRouterChatOptions.builder().model("google/gemini-2.5-flash"))
        .call()
        .content();
```

### Audio input

Bytes or a data URL; remote URLs are rejected.

```java
UserMessage message =
    UserMessage.builder()
        .text("Transcribe this clip.")
        .media(
            Media.builder()
                .mimeType(MimeTypeUtils.parseMimeType("audio/wav"))
                .data(Files.readAllBytes(Path.of("clip.wav")))
                .build())
        .build();
String transcript =
    chatClient
        .prompt()
        .messages(message)
        .options(OpenRouterChatOptions.builder().model("google/gemini-2.5-flash"))
        .call()
        .content();
```

### Video input

URL support depends on the provider.

```java
UserMessage message =
    UserMessage.builder()
        .text("What happens in this video?")
        .media(
            Media.builder()
                .mimeType(MimeTypeUtils.parseMimeType("video/mp4"))
                .data(URI.create("https://example.com/clip.mp4"))
                .build())
        .build();
String answer =
    chatClient
        .prompt()
        .messages(message)
        .options(OpenRouterChatOptions.builder().model("google/gemini-2.5-flash"))
        .call()
        .content();
```

## Image and audio output

### Images from a chat model

Images next to text in a reply.

```java
ChatResponse response =
    chatClient
        .prompt()
        .user("Draw a lighthouse at dusk.")
        .options(
            OpenRouterChatOptions.builder()
                .model("google/gemini-2.5-flash-image")
                .modalities(OpenRouterModality.IMAGE, OpenRouterModality.TEXT))
        .call()
        .chatResponse();
for (Media image : response.getResult().getOutput().getMedia()) {
  byte[] png = OpenRouterMedia.bytes(image);
}
```

### Audio output

Streaming only.

```java
Flux<ChatResponse> stream =
    chatClient
        .prompt()
        .user("Say hello.")
        .options(
            OpenRouterChatOptions.builder()
                .model("openai/gpt-audio-mini")
                .modalities(OpenRouterModality.TEXT, OpenRouterModality.AUDIO)
                .audio(new OpenRouterAudioOptions("alloy", "pcm16")))
        .stream()
        .chatResponse();
stream.subscribe(
    response ->
        response
            .getResults()
            .forEach(
                result ->
                    result
                        .getOutput()
                        .getMedia()
                        .forEach(
                            media -> {
                              byte[] audio = OpenRouterMedia.bytes(media);
                            })));
```

## Caching, usage and low-level

### Prompt cache breakpoint

Cache a stable prompt prefix.

```java
String reference = "Reference material to reuse.\n";
UserMessage message =
    UserMessage.builder()
        .text(reference + "Answer this turn's question.")
        .metadata(
            Map.of(
                OpenRouterCacheBreakpoint.METADATA_KEY,
                List.of(new OpenRouterCacheBreakpoint(reference.length()))))
        .build();
String answer = chatClient.prompt().messages(message).call().content();
```

### Prompt cache options

Explicit caching and a 12-hour lifetime on OpenAI models.

```java
String answer =
    chatClient
        .prompt()
        .messages(message) // carries an OpenRouterCacheBreakpoint
        .options(
            OpenRouterChatOptions.builder()
                .promptCacheKey("example-app")
                .promptCacheOptions(
                    OpenRouterPromptCacheOptions.explicit(OpenRouterPromptCacheOptions.TTL_12_HOURS)))
        .call()
        .content();
```

### Usage and cost

Credits charged, tokens used.

```java
ChatResponse response = chatClient.prompt().user("Say hello.").call().chatResponse();
OpenRouterUsage usage = OpenRouterUsage.from(response);
Double cost = usage.getCost(); // null when not reported
```

### Extra request fields

Any OpenRouter field without a typed option, in both request modes. This turns off context compression, which OpenRouter applies by default to models with a context of 8,192 tokens or less.

```java
String answer =
    chatClient
        .prompt()
        .user("Say hello.")
        .options(
            OpenRouterChatOptions.builder()
                .extraBody(
                    Map.of(
                        "plugins",
                        List.of(Map.of("id", "context-compression", "enabled", false)))))
        .call()
        .content();
```

`providerExtraBody` does the same inside the `provider` object, for fields such as `only`, `zdr`, `tee` and `options`. A field that has a typed option, such as `model`, `tools` or `stop`, is rejected, so nothing is replaced silently. The values are sent as they are, and OpenRouter validates them.

Both maps are also Boot properties, `spring.ai.openrouter.chat.extra-body` and `provider-extra-body`. As with Spring AI's OpenAI `extra-body`, Boot binds a list inside such a map as a map keyed by index, so set a field that contains a list, such as `plugins`, in Java. `provider-extra-body.only` is the one list that works as a property. YAML keeps numbers and booleans, and a properties file gives strings.

### Low-level request

Inject OpenRouterApi; no Spring AI types.

```java
ChatCompletionRequest request =
    ChatCompletionRequest.builder()
        .model("openai/gpt-oss-120b")
        .messages(List.of(new ChatMessage("user", "Say hello.", null, null, null)))
        .build();
ChatCompletionResponse response = openRouterApi.chatCompletion(request);
```

## Good to know

- **Request modes:** use Chat Completions, the default. Responses is experimental, and an option that it does not support fails before the request.
- **Strict tools:** the library checks a strict schema and never rewrites it. Keep every parameter required, and write an optional value as a nullable type.
- **Tool failures:** a custom `ToolCallingManager` bean must be built with `OpenRouterToolCallingManagers.withFailurePolicy(...)`, or startup fails.
- **Prompt cache options:** only OpenAI models that support explicit prompt caching accept `promptCacheOptions`. Other OpenAI models reject the request with HTTP 400.
- **Audio output:** only streaming Chat Completions returns audio. PCM bytes are raw audio, not a WAV file.

Errors, retries, timeouts and cost are on the [Production](production.md) page.
