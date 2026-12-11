package example;

import java.util.ArrayList;
import java.util.List;

public final class RawList {

	private RawList() {
	}

	public static List names() {
		return new ArrayList<String>();
	}

}
