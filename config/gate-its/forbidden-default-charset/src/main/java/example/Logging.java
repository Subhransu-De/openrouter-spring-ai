package example;

import java.lang.reflect.Field;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Logging {

	private static final Logger LOGGER = LoggerFactory.getLogger(Logging.class);

	private Logging() {
	}

	public static void open(Field field) {
		LOGGER.info("opening {}", field);
		field.setAccessible(true);
	}

}
