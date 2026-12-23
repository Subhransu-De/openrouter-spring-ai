package de.subhransu.openrouter.springai.chat;

public enum OpenRouterServiceTier {

	AUTO("auto"), DEFAULT("default"), FLEX("flex"), PRIORITY("priority"),

	/** An alias that OpenRouter accepts for {@link #PRIORITY}. */
	FAST("fast"),

	SCALE("scale"),

	/** Prefers ultrafast endpoints, then priority, then default ones. */
	ULTRAFAST("ultrafast");

	private final String value;

	OpenRouterServiceTier(String value) {
		this.value = value;
	}

	public String value() {
		return this.value;
	}

}
