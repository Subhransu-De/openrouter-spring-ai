package example;

import static org.assertj.core.api.Assertions.assertThat;

final class TargetCheck {

	private TargetCheck() {
	}

	static void check() {
		assertThat(Target.host()).isEqualTo("example.org");
	}

}
