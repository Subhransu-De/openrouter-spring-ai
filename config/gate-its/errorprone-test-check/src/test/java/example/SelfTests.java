package example;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SelfTests {

	@Test
	void comparesValueWithItself() {
		String value = "x";
		assertThat(value).isEqualTo(value);
	}

}
