package com.leeyne.logistics.service;

import com.leeyne.logistics.exception.BusinessException;
import com.leeyne.logistics.exception.ErrorCode;
import com.leeyne.logistics.mapper.PlanningJobMapper;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

class PlanningJobProcessorTest {
    private final ObjectMapper json = new ObjectMapper();
    private final PlanningJobProcessor processor = new PlanningJobProcessor(
            mock(AmapClient.class), mock(PlanningJobMapper.class), json, mock(PlatformTransactionManager.class)
    );

    @Test
    void parsesValidAmapResultsInOriginOrder() {
        Object[] legs = ReflectionTestUtils.invokeMethod(processor, "parseDrivingLegs", """
                {
                  "status": "1",
                  "results": [
                    {"origin_id": "2", "distance": "2400", "duration": "420"},
                    {"origin_id": "1", "distance": "1500", "duration": "300"}
                  ]
                }
                """, 2);

        JsonNode result = json.valueToTree(legs);
        assertEquals(2, result.size());
        assertEquals(1500, result.get(0).path("distanceMeters").longValue());
        assertEquals(300, result.get(0).path("travelSeconds").longValue());
        assertEquals(2400, result.get(1).path("distanceMeters").longValue());
        assertEquals(420, result.get(1).path("travelSeconds").longValue());
    }

    @Test
    void rejectsAmapResultsThatAreNotAnArray() {
        var error = assertThrows(BusinessException.class, () -> ReflectionTestUtils.invokeMethod(
                processor, "parseDrivingLegs", """
                        {"status": "1", "results": {"distance": "1500"}}
                        """, 1
        ));

        assertEquals(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE, error.getCode());
    }
}
