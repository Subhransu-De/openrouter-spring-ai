package example;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CoveredTests {

	@Test
	void coversEnoughLinesToPassBundleFloor() {
		assertEquals(210, Covered.compute(0));
	}

}
