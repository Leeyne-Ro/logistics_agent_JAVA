package com.leeyne.logistics.service;

import com.leeyne.logistics.mapper.TaskMapper;
import org.springframework.stereotype.Service;

@Service
public class TaskService {
    private final TaskMapper taskMapper;

    public TaskService(TaskMapper taskMapper) {
        this.taskMapper = taskMapper;
    }


}
