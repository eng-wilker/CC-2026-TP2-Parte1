package cc.serverless;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class MaintenanceFunctionsTest {
	@Test
	void requiresConfiguredKeyAndExactMatch() {
		assertFalse(MaintenanceFunctions.isAuthorized(null, "secret"));
		assertFalse(MaintenanceFunctions.isAuthorized("secret", null));
		assertFalse(MaintenanceFunctions.isAuthorized("secret", "Secret"));
		assertTrue(MaintenanceFunctions.isAuthorized("secret", "secret"));
	}
}
