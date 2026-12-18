package example;

public final class NewRules {

	private NewRules() {
	}

	public static boolean run(boolean first, boolean second, Object value) {
		int count = 1;
		if (first) {
			if (second) {
				return value.toString().isEmpty();
			}
		}
		if (first == true) {
			return true;
		}
		else {
			return false;
		}
	}

	public static long widen(int value) {
		return (long) value;
	}

}
