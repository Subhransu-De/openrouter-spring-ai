package example;

import java.util.Collections;
import java.util.Map;

public final class Defaults {

	private Defaults() {
	}

	public static Map<String, String> none() {
		return Collections.emptyMap();
	}

}
