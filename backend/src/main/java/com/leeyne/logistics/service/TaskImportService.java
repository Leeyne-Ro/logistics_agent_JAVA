package com.leeyne.logistics.service;

import com.leeyne.logistics.dto.request.task.TaskImportRow;
import com.leeyne.logistics.dto.response.TaskImportConfirmResponse;
import com.leeyne.logistics.dto.response.TaskImportError;
import com.leeyne.logistics.dto.response.TaskImportPreviewResponse;
import com.leeyne.logistics.entity.Store;
import com.leeyne.logistics.entity.Task;
import com.leeyne.logistics.entity.Warehouse;
import com.leeyne.logistics.exception.BusinessException;
import com.leeyne.logistics.exception.ErrorCode;
import com.leeyne.logistics.mapper.StoreMapper;
import com.leeyne.logistics.mapper.TaskMapper;
import com.leeyne.logistics.mapper.WarehouseMapper;
import com.leeyne.logistics.security.CurrentAccount;
import com.leeyne.logistics.util.StoreDisplayCode;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.*;

@Service
public class TaskImportService {
    private final MessageSource messageSource;
    private final TaskMapper taskMapper;
    private final StoreMapper storeMapper;
    private final CurrentAccount currentAccount;
    private final WarehouseMapper warehouseMapper;
    private final TaskCsvParser taskCsvParser;
    private static final DateTimeFormatter CSV_TIME_FORMAT =
            DateTimeFormatter.ofPattern("HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);

    private record ReceivingRequirements(LocalDateTime startUtc, LocalDateTime endUtc, int serviceSeconds) {}

    private record ValidatedRow(
            long rowNumber,
            String externalTaskNo,
            Store store,
            LocalDate businessDate,
            BigDecimal weightKg,
            BigDecimal volumeM3,
            ReceivingRequirements receiving,
            String remark
    ) {}

    private record ValidationResult(List<ValidatedRow> validRows, List<TaskImportError> errors) {}

    public TaskImportService(MessageSource messageSource, TaskMapper taskMapper, StoreMapper storeMapper, CurrentAccount currentAccount, WarehouseMapper warehouseMapper, TaskCsvParser taskCsvParser) {
        this.messageSource = messageSource;
        this.taskMapper = taskMapper;
        this.storeMapper = storeMapper;
        this.currentAccount = currentAccount;
        this.warehouseMapper = warehouseMapper;
        this.taskCsvParser = taskCsvParser;
    }

    private String validateExternalTaskNo(TaskImportRow row, Set<String> seenNumbers, List<TaskImportError> errors) {
        String externalTaskNo = row.externalTaskNo() == null ? "" : row.externalTaskNo().strip();

        if (externalTaskNo.isEmpty()) {
            addError(errors, row, "externalTaskNo", "REQUIRED", "validation.required");
            return null;
        }

        if (externalTaskNo.length() > 64) {
            addError(errors, row, "externalTaskNo", "TOO_LONG", "task.import.externalTaskNo.tooLong");
            return null;
        }

        if (!seenNumbers.add(externalTaskNo)) {
            addError(errors, row, "externalTaskNo", "DUPLICATE_IN_FILE", "task.import.externalTaskNo.duplicateInFile");
            return null;
        }

        return externalTaskNo;
    }

    private void addError(List<TaskImportError> errors, TaskImportRow row, String field, String code, String messageKey) {
        String message = messageSource.getMessage(messageKey, null, LocaleContextHolder.getLocale());
        errors.add(new TaskImportError(row.rowNumber(), field, code, message));
    }

    private Map<Long, String> validateExternalTaskNumbers(long warehouseId, List<TaskImportRow> rows, List<TaskImportError> errors) {
        Set<String> seenExternalTaskNos = new HashSet<>();
        Map<Long, String> externalTaskNosByRow = new HashMap<>();

        for (TaskImportRow row : rows) {
            String externalTaskNo = validateExternalTaskNo(row, seenExternalTaskNos, errors);
            if (externalTaskNo != null) {
                externalTaskNosByRow.put(row.rowNumber(), externalTaskNo);
            }
        }

        if (externalTaskNosByRow.isEmpty()) return externalTaskNosByRow;

        Set<String> existingExternalTaskNos = Set.copyOf(
                taskMapper.findExistingExternalTaskNos(warehouseId, List.copyOf(externalTaskNosByRow.values()))
        );

        for (TaskImportRow row : rows) {
            String externalTaskNo = externalTaskNosByRow.get(row.rowNumber());
            if (externalTaskNo != null && existingExternalTaskNos.contains(externalTaskNo)) {
                addError(errors, row, "externalTaskNo", "TASK_EXTERNAL_NO_DUPLICATE", "TASK_EXTERNAL_NO_DUPLICATE");
                externalTaskNosByRow.remove(row.rowNumber());
            }
        }

        return externalTaskNosByRow;
    }

    private Long validateStoreCode(TaskImportRow row, List<TaskImportError> errors) {
        String storeCode = row.storeCode() == null ? "" : row.storeCode().strip();

        if (storeCode.isEmpty()) {
            addError(errors, row, "storeCode", "REQUIRED", "validation.required");
            return null;
        }

        Long storeId = StoreDisplayCode.parse(storeCode);
        if (storeId == null) {
            addError(errors, row, "storeCode", "INVALID_STORE_CODE", "task.import.storeCode.invalid");
        }

        return storeId;
    }

    private Map<Long, Store> validateStores(List<TaskImportRow> rows, List<TaskImportError> errors, boolean lockReferences) {
        Map<Long, Long> storeIdsByRow = new HashMap<>();

        for (TaskImportRow row : rows) {
            Long storeId = validateStoreCode(row, errors);
            if (storeId != null) {
                storeIdsByRow.put(row.rowNumber(), storeId);
            }
        }

        if (storeIdsByRow.isEmpty()) return Map.of();

        List<Long> storeIds = storeIdsByRow.values().stream().distinct().sorted().toList();

        Map<Long, Store> storesById = new HashMap<>();

        if (lockReferences) {
            for (Long storeId : storeIds) {
                Store store = storeMapper.getStoreByIdForUpdate(storeId);
                if (store != null) {
                    storesById.put(store.getId(), store);
                }
            }
        } else {
            for (Store store : storeMapper.findByIds(storeIds)) {
                storesById.put(store.getId(), store);
            }
        }

        Map<Long, Store> validStoresByRow = new HashMap<>();

        for (TaskImportRow row : rows) {
            Long storeId = storeIdsByRow.get(row.rowNumber());
            if (storeId == null) continue;

            Store store = storesById.get(storeId);
            if (store == null) {
                addError(errors, row, "storeCode", "STORE_NOT_FOUND", "STORE_NOT_FOUND");
            } else if (!Boolean.TRUE.equals(store.getEnabled())) {
                addError(errors, row, "storeCode", "STORE_DISABLED", "STORE_DISABLED");
            } else {
                validStoresByRow.put(row.rowNumber(), store);
            }
        }

        return validStoresByRow;
    }

    private LocalDate validateBusinessDate(TaskImportRow row, List<TaskImportError> errors) {
        String text = row.businessDate().strip();

        if (text.isEmpty()) {
            addError(errors, row, "businessDate", "REQUIRED", "validation.required");
            return null;
        }

        try {
            LocalDate businessDate = LocalDate.parse(text);
            if (text.length() == 10 && businessDate.getYear() >= 1000) {
                return businessDate;
            }
        } catch (DateTimeParseException e) {
            // 统一在下面记录格式错误。
        }

        addError(errors, row, "businessDate", "INVALID_DATE", "task.import.date.invalid");
        return null;
    }

    private BigDecimal validatePositiveDecimal(
            TaskImportRow row, String rawValue, String field,
            int maxIntegerDigits, int maxFractionDigits,
            List<TaskImportError> errors
    ) {
        String text = rawValue.strip();

        if (text.isEmpty()) {
            addError(errors, row, field, "REQUIRED", "validation.required");
            return null;
        }

        if (!text.matches("[+-]?[0-9]+(?:\\.[0-9]+)?")) {
            addError(errors, row, field, "INVALID_NUMBER", "task.import.number.invalid");
            return null;
        }

        BigDecimal decimalValue = new BigDecimal(text);
        if (decimalValue.signum() <= 0) {
            addError(errors, row, field, "NON_POSITIVE", "validation.number.positive");
            return null;
        }

        int integerDigits = Math.max(0, decimalValue.precision() - decimalValue.scale());
        if (integerDigits > maxIntegerDigits || decimalValue.scale() > maxFractionDigits) {
            addError(errors, row, field, "INVALID_PRECISION", "task.import.number.precision");
            return null;
        }

        return decimalValue;
    }

    private LocalTime parseReceiveTime(
            TaskImportRow row,
            String rawValue,
            String field,
            List<TaskImportError> errors
    ) {
        String text = rawValue.strip();
        if (text.isEmpty()) return null;

        try {
            return LocalTime.parse(text, CSV_TIME_FORMAT);
        } catch (DateTimeParseException e) {
            addError(errors, row, field, "INVALID_TIME", "task.import.time.invalid");
            return null;
        }
    }

    private Integer parseServiceDuration(TaskImportRow row, List<TaskImportError> errors) {
        String text = row.serviceDurationSeconds().strip();
        if (text.isEmpty()) return null;

        try {
            int seconds = Integer.parseInt(text);
            if (seconds >= 0 && seconds <= 86399) return seconds;
        } catch (NumberFormatException e) {
            // 在下面统一记录错误。
        }

        addError(errors, row, "serviceDurationSeconds", "INVALID_DURATION", "task.import.duration.invalid");
        return null;
    }

    private ReceivingRequirements validateReceivingRequirements(TaskImportRow row, LocalDate businessDate, Store store, List<TaskImportError> errors) {
        int errorsBeforeParsing = errors.size();

        LocalTime receiveStart = parseReceiveTime(row, row.receiveWindowStart(), "receiveWindowStart", errors);
        LocalTime receiveEnd = parseReceiveTime(row, row.receiveWindowEnd(), "receiveWindowEnd", errors);
        Integer serviceDurationSeconds = parseServiceDuration(row, errors);

        if (errors.size() > errorsBeforeParsing || businessDate == null || store == null) {
            return null;
        }

        if (receiveStart == null && receiveEnd == null) {
            receiveStart = store.getDefaultReceiveStart();
            receiveEnd = store.getDefaultReceiveEnd();
        }
        if (serviceDurationSeconds == null) {
            serviceDurationSeconds = store.getDefaultServiceDurationSeconds();
        }

        try {
            var receiveWindow = TaskService.resolveReceiveWindow(businessDate, receiveStart, receiveEnd, serviceDurationSeconds);
            return new ReceivingRequirements(receiveWindow.startUtc(), receiveWindow.endUtc(), serviceDurationSeconds);
        } catch (BusinessException e) {
            String code = e.getCode().name();
            String field = e.getCode() == ErrorCode.TASK_SERVICE_DURATION_INVALID
                    ? "serviceDurationSeconds"
                    : (receiveStart == null ? "receiveWindowStart" : "receiveWindowEnd");

            addError(errors, row, field, code, code);
            return null;
        }
    }

    private ValidationResult validateRows(long warehouseId, List<TaskImportRow> rows, boolean lockReferences) {
        List<TaskImportError> errors = new ArrayList<>();
        Map<Long, Store> storesByRow = validateStores(rows, errors, lockReferences);

        if (lockReferences) {
            requireEnabledWarehouse(warehouseMapper.getWarehouseByIdForUpdate(warehouseId));
        }

        Map<Long, String> externalTaskNosByRow = validateExternalTaskNumbers(warehouseId, rows, errors);
        List<ValidatedRow> validRows = new ArrayList<>();

        for (TaskImportRow row : rows) {
            String externalTaskNo = externalTaskNosByRow.get(row.rowNumber());
            Store store = storesByRow.get(row.rowNumber());

            int errorsBeforeRow = errors.size();

            LocalDate businessDate = validateBusinessDate(row, errors);
            BigDecimal weightKg = validatePositiveDecimal(
                    row, row.weightKg(), "weightKg", 7, 3, errors
            );
            BigDecimal volumeM3 = validatePositiveDecimal(
                    row, row.volumeM3(), "volumeM3", 4, 6, errors
            );
            ReceivingRequirements receivingRequirements = validateReceivingRequirements(
                    row, businessDate, store, errors
            );

            String remark = row.remark().strip();
            if (remark.length() > 200) {
                addError(errors, row, "remark", "TOO_LONG", "task.import.remark.tooLong");
            }

            if (externalTaskNo != null && store != null && errors.size() == errorsBeforeRow) {
                validRows.add(new ValidatedRow(
                        row.rowNumber(),
                        externalTaskNo,
                        store,
                        businessDate,
                        weightKg,
                        volumeM3,
                        receivingRequirements,
                        remark.isEmpty() ? null : remark
                ));
            }
        }

        errors.sort(Comparator.comparingLong(TaskImportError::rowNumber));
        return new ValidationResult(List.copyOf(validRows), List.copyOf(errors));
    }

    public TaskImportPreviewResponse preview(Long requestedWarehouseId, InputStream input) {
        long warehouseId = TaskService.resolveTaskWarehouseId(
                currentAccount.getLoginUser(), requestedWarehouseId
        );

        Warehouse warehouse = warehouseMapper.getWarehouseById(warehouseId);
        if (warehouse == null) {
            throw new BusinessException(ErrorCode.WAREHOUSE_NOT_FOUND);
        }
        if (!Boolean.TRUE.equals(warehouse.getEnabled())) {
            throw new BusinessException(ErrorCode.WAREHOUSE_DISABLED);
        }

        requireEnabledWarehouse(warehouseMapper.getWarehouseById(warehouseId));

        List<TaskImportRow> importRows = parseRows(input);
        ValidationResult validationResult = validateRows(warehouseId, importRows, false);

        return new TaskImportPreviewResponse(
                warehouseId,
                importRows.size(),
                validationResult.validRows().size(),
                validationResult.errors().isEmpty(),
                validationResult.errors()
        );
    }

    private List<TaskImportRow> parseRows(InputStream input) {
        try {
            return taskCsvParser.parse(input);
        } catch (IOException | IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.TASK_IMPORT_FILE_INVALID, e);
        }
    }

    private void requireEnabledWarehouse(Warehouse warehouse) {
        if (warehouse == null) {
            throw new BusinessException(ErrorCode.WAREHOUSE_NOT_FOUND);
        }
        if (!Boolean.TRUE.equals(warehouse.getEnabled())) {
            throw new BusinessException(ErrorCode.WAREHOUSE_DISABLED);
        }
    }

    @Transactional
    public TaskImportConfirmResponse confirm(Long requestedWarehouseId, InputStream input) {
        var loginUser = currentAccount.getLoginUser();
        long warehouseId = TaskService.resolveTaskWarehouseId(loginUser, requestedWarehouseId);

        List<TaskImportRow> importRows = parseRows(input);
        ValidationResult validationResult = validateRows(warehouseId, importRows, true);

        if (!validationResult.errors().isEmpty()) {
            return new TaskImportConfirmResponse(warehouseId, importRows.size(), 0, validationResult.errors());
        }

        try {
            for (ValidatedRow row : validationResult.validRows()) {
                Task task = toTask(row, warehouseId, loginUser.getId());

                if (taskMapper.insert(task) != 1 || task.getId() == null) {
                    throw new IllegalStateException("写入导入任务失败");
                }
            }
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.TASK_EXTERNAL_NO_DUPLICATE, e);
        }

        return new TaskImportConfirmResponse(warehouseId, importRows.size(), validationResult.validRows().size(), List.of());
    }

    private Task toTask(ValidatedRow row, long warehouseId, long operatorId) {
        Store store = row.store();
        ReceivingRequirements receiving = row.receiving();

        Task task = new Task();
        task.setWarehouseId(warehouseId);
        task.setExternalTaskNo(row.externalTaskNo());
        task.setSourceType("csv");
        task.setBusinessDate(row.businessDate());

        task.setStoreId(store.getId());
        task.setStoreNameSnapshot(store.getName());
        task.setDeliveryAddress(store.getAddress());
        task.setLongitude(store.getLongitude());
        task.setLatitude(store.getLatitude());

        task.setWeightKg(row.weightKg());
        task.setVolumeM3(row.volumeM3());
        task.setReceiveWindowStart(receiving.startUtc());
        task.setReceiveWindowEnd(receiving.endUtc());
        task.setServiceDurationSeconds(receiving.serviceSeconds());
        task.setRemark(row.remark());
        task.setCreatedBy(operatorId);
        task.setUpdatedBy(operatorId);

        return task;
    }

}