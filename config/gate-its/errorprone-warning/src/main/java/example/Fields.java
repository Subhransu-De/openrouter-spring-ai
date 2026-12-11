package example;

public final class Fields {

	private Fields() {
	}

	public static String first(String csv) {
		return csv.split(",")[0];
	}

}
