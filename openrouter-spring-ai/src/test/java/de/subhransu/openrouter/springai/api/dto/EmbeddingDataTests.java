package de.subhransu.openrouter.springai.api.dto;

import static org.assertj.core.api.Assertions.assertThat;

import de.subhransu.openrouter.springai.api.dto.EmbeddingsResponse.EmbeddingData;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("embeddings")
@Tag("embeddings.response")
class EmbeddingDataTests {

	@Test
	void equalVectorsAreEqualRecordsWithMatchingHashCodeAndToString() {
		var first = new EmbeddingData("embedding", 0, new float[] { 0.1f, 0.2f });
		var second = new EmbeddingData("embedding", 0, new float[] { 0.1f, 0.2f });

		assertThat(first).isEqualTo(second).hasSameHashCodeAs(second);
		assertThat(first).hasToString("EmbeddingData[object=embedding, index=0, embedding=[0.1, 0.2]]");
	}

	@Test
	void differentFieldsOrVectorsAreNotEqual() {
		var base = new EmbeddingData("embedding", 0, new float[] { 0.1f });

		assertThat(base).isNotEqualTo(new EmbeddingData("embedding", 0, new float[] { 0.2f }));
		assertThat(base).isNotEqualTo(new EmbeddingData("embedding", 0, null));
		assertThat(base).isNotEqualTo(new EmbeddingData("other", 0, new float[] { 0.1f }));
		assertThat(base).isNotEqualTo(new EmbeddingData("embedding", 1, new float[] { 0.1f }));
		assertThat(base).isNotEqualTo("not an embedding");
		assertThat(new EmbeddingData(null, null, null)).isEqualTo(new EmbeddingData(null, null, null));
	}

	@Test
	void fourArgumentResponseConstructorLeavesErrorNull() {
		var response = new EmbeddingsResponse("list", List.of(), "synthetic/embed", null);

		assertThat(response.error()).isNull();
		assertThat(response.object()).isEqualTo("list");
		assertThat(response.model()).isEqualTo("synthetic/embed");
	}

}
