package com.leeyne.logistics.service;

import com.leeyne.logistics.dto.request.task.TaskImportRow;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Component;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

@Component
public class TaskCsvParser {
    private static final List<String> HEADERS = List.of(
            "externalTaskNo", "storeCode", "businessDate", "weightKg", "volumeM3",
            "receiveWindowStart", "receiveWindowEnd", "serviceDurationSeconds", "remark"
    );

    private static final CSVFormat FORMAT = CSVFormat.RFC4180;

    public List<TaskImportRow> parse(InputStream input) throws IOException {
        try (var reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8.newDecoder()))) {
            reader.mark(1);
            if (reader.read() != '\uFEFF') reader.reset();

            try (CSVParser parser = FORMAT.parse(reader)) {
                var csvRecords = parser.iterator();

                if (!csvRecords.hasNext() || !csvRecords.next().toList().equals(HEADERS)) {
                    throw new IllegalArgumentException("CSV 表头与模板不一致");
                }

                List<TaskImportRow> importRows = new ArrayList<>();

                while (csvRecords.hasNext()) {
                    CSVRecord csvRecord = csvRecords.next();
                    if (csvRecord.size() != HEADERS.size()) {
                        throw new IllegalArgumentException("CSV 第 " + csvRecord.getRecordNumber() + " 条记录应有 9 列");
                    }

                    importRows.add(new TaskImportRow(
                            csvRecord.getRecordNumber(),
                            csvRecord.get(0), csvRecord.get(1), csvRecord.get(2),
                            csvRecord.get(3), csvRecord.get(4), csvRecord.get(5),
                            csvRecord.get(6), csvRecord.get(7), csvRecord.get(8)
                    ));
                }

                if (importRows.isEmpty()) {
                    throw new IllegalArgumentException("CSV 至少需要一条任务记录");
                }

                return importRows;
            }
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
    }
}
