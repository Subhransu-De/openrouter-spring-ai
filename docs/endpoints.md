# Other endpoints

OpenRouter endpoints that have no Spring AI interface: rerank, the model catalogue, generations, credits, the API key, videos, asynchronous jobs and batches. They are methods of `OpenRouterApi`, the low-level client that Boot creates. A response record has fields for the common values, and `extensions()` holds the others by wire name.

The examples use an injected `OpenRouterApi openRouterApi`. These methods do not retry.

## Rerank

Sort documents by how well they answer a query.

```java
RerankResponse response =
    openRouterApi.rerank(
        new RerankRequest(
            "cohere/rerank-5-fast",
            "What is the capital of France?",
            List.of("Paris is the capital of France.", "Berlin is the capital of Germany."),
            1));
int best = response.results().get(0).index();
```

Spring AI's `RetrievalAugmentationAdvisor`, from `spring-ai-rag`, takes a `DocumentPostProcessor`. This one reranks what the retriever found.

```java
DocumentPostProcessor reranker =
    (query, documents) ->
        documents.isEmpty()
            ? documents
            : openRouterApi
                .rerank(
                    new RerankRequest(
                        "cohere/rerank-5-fast",
                        query.text(),
                        documents.stream().map(Document::getText).toList(),
                        5))
                .results()
                .stream()
                .map(
                    result ->
                        documents.get(result.index()).mutate().score(result.relevanceScore()).build())
                .toList();
RetrievalAugmentationAdvisor advisor =
    RetrievalAugmentationAdvisor.builder()
        .documentRetriever(retriever)
        .documentPostProcessors(reranker)
        .build();
```

## Models

Find a model by what it can do.

```java
List<ModelsResponse.Model> models =
    openRouterApi
        .models(Map.of("supported_parameters", "tools", "output_modalities", "text", "limit", 20))
        .data();
ModelsResponse.Model model = openRouterApi.model("openai/gpt-5.4-mini").data();
String promptPrice = (String) model.pricing().get("prompt"); // USD per token
```

- `userModels(...)` lists only the models that your provider and privacy settings allow.
- `modelEndpoints("openai/gpt-5.4-mini")` lists the providers of a model with their prices and limits.
- `endpointModels("/videos")` lists the models of one endpoint and what each supports. It also takes `/images`, `/audio/speech`, `/audio/transcriptions`, `/embeddings` and `/rerank`.

## Cost, credits and limits

```java
Double cost = openRouterApi.generation(chatResponse.getMetadata().getId()).data().totalCost();
CreditsResponse.Credits credits = openRouterApi.credits().data();
Double left = openRouterApi.key().data().limitRemaining(); // null without a limit
```

The cost of a request is already in its response. See [Usage and cost](chat.md#usage-and-cost).

## Videos

A video is a job: start it, then poll until it ends.

```java
JobResponse job =
    openRouterApi.createVideoJob(
        new VideosRequest("google/veo-3.1", "A lighthouse at dusk", Map.of("duration", 8)),
        Map.of("Idempotency-Key", orderId));
// Later, for example from a scheduled task:
JobResponse current = openRouterApi.videoJob(job.id());
if ("completed".equals(current.status())) {
  Flux<DataBuffer> video =
      openRouterApi.videoContent(job.id(), 0).map(DefaultDataBufferFactory.sharedInstance::wrap);
  DataBufferUtils.write(video, Path.of("lighthouse.mp4")).block();
}
```

Which fields a model takes, such as `duration`, `resolution`, `input_references` or `callback_url`, is in `endpointModels("/videos")`. The status ends as `completed`, `failed`, `cancelled` or `expired`.

Jobs are polled through the client's base URL, never through a URL from the response, so the key goes only to OpenRouter. With [regional routing](https://openrouter.ai/docs/guides/features/in-region-routing), set `spring.ai.openrouter.base-url` to the regional address, such as `https://eu.openrouter.ai/api/v1`, for the job and its polls alike.

## Image and speech jobs

The same for a request that is too slow to wait for. The result is a download link.

```java
JobResponse job = openRouterApi.createSpeechJob(speechRequest, Map.of());
String url = openRouterApi.speechJob(job.id()).url(); // null until the job is completed
```

`createImageJob(...)` and `imageJob(...)` do the same for an `ImagesRequest`, with the links in `urls()`. Anyone who has a link can use it until it expires.

## Batches

Many requests to one endpoint and model that run in the background, usually within 24 hours.

```java
BatchResponse batch =
    openRouterApi.createBatch(
        new BatchRequest(
            "/v1/chat/completions", "openai/gpt-5.4-mini", null, null,
            List.of(new BatchRequest.Item("ticket-1", chatCompletionRequest))));
// Later, for example from a scheduled task. Until the batch ends, this fails with HTTP 409.
String cursor = null;
do {
  BatchResultsResponse page = openRouterApi.batchResults(batch.id(), cursor);
  for (BatchResponse.Result result : page.data()) {
    Object body = result.response() != null ? result.response().get("body") : result.error();
  }
  cursor = page.nextCursor();
} while (cursor != null);
```

Poll `batchResults(...)`, not `batch(...)`: a finished batch holds all its results inline, which can pass the response size limit. `batches(...)` lists batches, `cancelBatch(...)` stops one and `deleteBatch(...)` removes a finished one with its results. The requests are sent inline; a batch from a file in cloud storage (`input`) is not supported.
