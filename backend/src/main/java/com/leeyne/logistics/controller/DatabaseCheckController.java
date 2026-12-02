package com.leeyne.logistics.controller;

import com.leeyne.logistics.mapper.DatabaseCheckMapper;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping()
public class DatabaseCheckController {

    private final DatabaseCheckMapper databaseCheckMapper;

    public DatabaseCheckController(DatabaseCheckMapper databaseCheckMapper) {
        this.databaseCheckMapper = databaseCheckMapper;
    }

    @GetMapping("/db-check")
    public Map<String, Object> checkDatabase() {
        Integer connectionStatus = databaseCheckMapper.checkConnection();
        return Map.of(
                "message", "数据库连接成功",
                "result", connectionStatus
        );
    }

}
