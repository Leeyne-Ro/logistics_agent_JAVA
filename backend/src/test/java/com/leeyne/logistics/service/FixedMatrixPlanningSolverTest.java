package com.leeyne.logistics.service;

import com.leeyne.logistics.service.PlanningJobService.CapacitySnapshot;
import com.leeyne.logistics.service.PlanningJobService.PlanningInputSnapshot;
import com.leeyne.logistics.service.PlanningJobService.TaskSnapshot;
import com.leeyne.logistics.service.PlanningJobService.WarehouseSnapshot;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FixedMatrixPlanningSolverTest {
    private static final OffsetDateTime DEPARTURE = OffsetDateTime.parse("2030-01-01T09:00:00+08:00");
    private final FixedMatrixPlanningSolver solver = new FixedMatrixPlanningSolver();

    @Test
    void waitsForReceivingWindowAndUsesDirectedReturnLeg() {
        var input = input(List.of(task(101, "1.125", "0.000125", 20, 30, 300)),
                capacity("1.125", "0.000125", 40));
        var matrix = new RoadMatrix("test", 1, List.of(101L),
                new long[][]{{0, 700}, {1900, 0}}, new long[][]{{0, 600}, {900, 0}});

        var result = solver.solveWithOrTools(input, matrix);
        assertTrue(result.unassignedTaskIds().isEmpty());
        assertEquals(1, result.routes().size());
        var route = result.routes().getFirst();
        assertEquals(7, route.vehicleId());
        assertEquals(21, route.driverId());
        assertEquals(2600, route.distanceMeters());
        assertEquals(DEPARTURE.plusMinutes(40), route.returnAt());
        assertEquals(List.of(new FixedMatrixPlanningSolver.Stop(
                101, DEPARTURE.plusMinutes(10), DEPARTURE.plusMinutes(20), DEPARTURE.plusMinutes(25)
        )), route.stops());
    }

    @Test
    void rejectsWeightAndVolumeOveragesIndependently() {
        var tasks = List.of(
                task(101, "5.001", "0.500000", 0, 90, 300),
                task(102, "1.000", "1.000001", 0, 90, 300),
                task(103, "5.000", "1.000000", 0, 90, 300)
        );

        var result = solver.solveWithOrTools(input(tasks, capacity("5.000", "1.000000", 90)), fixedMatrix(tasks));

        assertEquals(List.of(101L, 102L), result.unassignedTaskIds());
        assertEquals(1, result.routes().size());
        assertEquals(List.of(103L), result.routes().getFirst().stops().stream()
                .map(FixedMatrixPlanningSolver.Stop::taskId).toList());
    }

    @Test
    void leavesExpiredAndTooLateToReturnTasksUnassigned() {
        var tasks = List.of(
                task(101, "1", "1", -20, -5, 300),
                task(102, "1", "1", 20, 45, 300)
        );

        var result = solver.solveWithOrTools(input(tasks, capacity("10", "10", 30)), fixedMatrix(tasks));

        assertTrue(result.routes().isEmpty());
        assertEquals(List.of(101L, 102L), result.unassignedTaskIds());
    }

    private static PlanningInputSnapshot input(List<TaskSnapshot> tasks, CapacitySnapshot capacity) {
        return new PlanningInputSnapshot(new WarehouseSnapshot(1, 1, BigDecimal.ZERO, BigDecimal.ZERO),
                DEPARTURE.toLocalDate(), DEPARTURE, tasks, List.of(capacity));
    }

    private static TaskSnapshot task(long id, String weight, String volume, int opens, int closes, int serviceSeconds) {
        return new TaskSnapshot(id, 1, BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal(weight), new BigDecimal(volume),
                DEPARTURE.plusMinutes(opens), DEPARTURE.plusMinutes(closes), serviceSeconds);
    }

    private static CapacitySnapshot capacity(String weight, String volume, int latestReturn) {
        return new CapacitySnapshot(7, 1, 21, 1, new BigDecimal(weight), new BigDecimal(volume),
                DEPARTURE.plusMinutes(latestReturn));
    }

    private static RoadMatrix fixedMatrix(List<TaskSnapshot> tasks) {
        int count = tasks.size() + 1;
        long[][] distances = new long[count][count];
        long[][] seconds = new long[count][count];
        for (int from = 0; from < count; from++) {
            for (int to = 0; to < count; to++) {
                if (from != to) {
                    distances[from][to] = 1000;
                    seconds[from][to] = 600;
                }
            }
        }
        return new RoadMatrix("test", 1, tasks.stream().map(TaskSnapshot::id).toList(), distances, seconds);
    }
}
