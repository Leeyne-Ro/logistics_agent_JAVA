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
                var records = parser.iterator();

                if (!records.hasNext() || !records.next().toList().equals(HEADERS)) {
                    throw new IllegalArgumentException("CSV 表头与模板不一致");
                }

                List<TaskImportRow> rows = new ArrayList<>();

                while (records.hasNext()) {
                    CSVRecord row = records.next();
                    if (row.size() != HEADERS.size()) {
                        throw new IllegalArgumentException("CSV 第 " + row.getRecordNumber() + " 条记录应有 9 列");
                    }

                    rows.add(new TaskImportRow(
                            row.getRecordNumber(),
                            row.get(0), row.get(1), row.get(2),
                            row.get(3), row.get(4), row.get(5),
                            row.get(6), row.get(7), row.get(8)
                    ));
                }

                if (rows.isEmpty()) {
                    throw new IllegalArgumentException("CSV 至少需要一条任务记录");
                }

                return rows;
            }
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
    }
}
