package com.studyhub.app;

import com.studyhub.app.controller.HealthController;
import com.studyhub.common.api.Result;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class StudyHubApplicationTests {

    @Test
    void healthControllerReturnsUp() {
        HealthController controller = new HealthController();
        Result<Map<String, String>> response = controller.health();
        assertNotNull(response);
        assertEquals("OK", response.getCode());
        assertEquals("UP", response.getData().get("status"));
    }
}
