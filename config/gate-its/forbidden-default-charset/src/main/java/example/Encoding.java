package example;

public final class Encoding {

	private Encoding() {
	}

	public static byte[] bytes(String value) {
		System.out.println(value);
		return value.getBytes();
	}

}
