# Embeddings

`OpenRouterEmbeddingModel` implements Spring AI's `EmbeddingModel`, and `OpenRouterDocumentEmbeddingModel` implements `DocumentEmbeddingModel` for text and image documents. Boot creates the first when `spring.ai.model.embedding` is `openrouter` or unset. The second is opt-in: set `spring.ai.model.embedding.multimodal=openrouter`.

The examples use an injected `EmbeddingModel embeddingModel` and `DocumentEmbeddingModel documentEmbeddingModel`.

## Text embedding

Works with Spring AI vector stores.

```java
float[] vector = embeddingModel.embed("The quick brown fox");
```

## Batch with options

Options merge with the defaults.

```java
EmbeddingResponse response =
    embeddingModel.call(
        new EmbeddingRequest(
            List.of("first text", "second text"),
            OpenRouterEmbeddingOptions.builder().dimensions(256).build()));
```

## Text and image documents

One vector space; needs a model that accepts images.

```java
Document caption = new Document("A boardwalk through a green meadow");
Document photo =
    new Document(
        new Media(MimeTypeUtils.IMAGE_PNG, URI.create("https://example.com/boardwalk.png")),
        Map.of());
EmbeddingResponse response =
    documentEmbeddingModel.call(new DocumentEmbeddingRequest(caption, photo));
```

## Options

Every option of `OpenRouterEmbeddingOptions`, for both models. Set it per request with the builder, or as a default under `spring.ai.openrouter.embedding`, in kebab case: `inputType` is `input-type`.

| Option           | What it sets                                                                                                                 |
| ---------------- | ---------------------------------------------------------------------------------------------------------------------------- |
| `model`          | Model id, such as `openai/text-embedding-3-small`                                                                            |
| `dimensions`     | Length of each vector, for models that can shorten it                                                                        |
| `inputType`      | Role of the text, such as `query` and `document`, or `search_query` and `search_document`. The values depend on the provider |
| `encodingFormat` | Leave it unset or use `float`, the only format that the library decodes                                                      |
| `provider`       | [Provider routing](chat.md#provider-routing) preferences                                                                     |
| `user`           | End-user identifier for OpenRouter                                                                                           |
| `sessionId`      | Groups related requests in OpenRouter's logs, at most 256 characters                                                         |
| `trace`          | [Trace fields](chat.md#sessions-and-traces) for observability                                                                |

`metadata-mode` is only a property; see below.

## Good to know

- **Metadata:** documents embed their raw text by default (`metadata-mode: none`). Set `spring.ai.openrouter.embedding.metadata-mode: embed` to include the metadata, as Spring AI's OpenAI model does.
- **Dimensions:** without configured dimensions, `dimensions()` makes a billable request to find them. Set `spring.ai.openrouter.embedding.dimensions` or the vector store's own setting.
