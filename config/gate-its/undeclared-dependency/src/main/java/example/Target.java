package example;

import org.apache.hc.core5.http.HttpHost;

public final class Target {

	private Target() {
	}

	public static String host() {
		return new HttpHost("example.org").getHostName();
	}

}
