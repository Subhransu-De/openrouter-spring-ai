package example;

@SuppressWarnings("PMD")
public final class Silenced {

	private Silenced() {
	}

	@SuppressWarnings("all")
	public static int value() {
		return 1;
	}

	public static int other() {
		return 2; // NOPMD
	}

}
