package com.leeyne.logistics.service;

import com.leeyne.logistics.dto.common.PageResponse;
import com.leeyne.logistics.dto.request.warehouse.WarehouseCreateRequest;
import com.leeyne.logistics.dto.request.warehouse.WarehouseStatusUpdateRequest;
import com.leeyne.logistics.dto.response.WarehouseResponse;
import com.leeyne.logistics.dto.request.warehouse.WarehouseUpdateRequest;
import com.leeyne.logistics.entity.Warehouse;
import com.leeyne.logistics.exception.BusinessException;
import com.leeyne.logistics.exception.ErrorCode;
import com.leeyne.logistics.mapper.UserMapper;
import com.leeyne.logistics.mapper.WarehouseMapper;

import org.springframework.stereotype.Service;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

@Service
public class WarehouseService {
    private final WarehouseMapper warehouseMapper;
    private final UserMapper userMapper;

    public WarehouseService(WarehouseMapper warehouseMapper, UserMapper userMapper) {
        this.warehouseMapper = warehouseMapper;
        this.userMapper = userMapper;
    }

    // 根据ID查询仓库
    public Warehouse getWarehouseById(Long id) {

        if (id<=0) {
            throw new BusinessException(ErrorCode.WAREHOUSE_ID_INVALID);
        }

        Warehouse warehouse = warehouseMapper.getWarehouseById(id);

        if (warehouse == null) {
            throw new BusinessException(ErrorCode.WAREHOUSE_NOT_FOUND);
        }

        return warehouse;
    }

    // 新增仓库
    @Transactional
    public Warehouse createWarehouse(WarehouseCreateRequest request) {

        // 1. 清理输入，确保检查和保存使用相同的地址
        String name = request.name().strip();
        String address = request.address().strip();

        // 2. 检查位置是否重复
        long duplicateLocationCount = warehouseMapper.countByLocation(address, request.longitude(), request.latitude(), null);
        if (duplicateLocationCount > 0) {
            throw new BusinessException(ErrorCode.WAREHOUSE_LOCATION_DUPLICATE);
        }

        // 3. 构造要保存的数据库实体
        Warehouse warehouse = new Warehouse();
        warehouse.setName(name);
        warehouse.setAddress(address);
        warehouse.setLongitude(request.longitude());
        warehouse.setLatitude(request.latitude());
        warehouse.setRemark(request.remark());

        // 4. 插入，处理并发请求引起的位置重复
        try {
            int insertedRows = warehouseMapper.insert(warehouse);
            if (insertedRows != 1) {
                throw new IllegalStateException("新增仓库异常");
            }
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.WAREHOUSE_LOCATION_DUPLICATE, e);
        }

        // 5. 根据回填的ID查询完整数据
        return getWarehouseById(warehouse.getId());
    }

    // 修改仓库
    @Transactional
    public Warehouse updateWarehouseInfo(Long id, WarehouseUpdateRequest request) {

        // 1. 检查仓库是否存在
        Warehouse existingWarehouse = getWarehouseById(id);

        // 2. 检查用户持有的版本是否过期
        if (!existingWarehouse.getVersion().equals(request.version())) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        // 3. 清理输入
        String name = request.name().strip();
        String address = request.address().strip();

        // 4. 检查是否与其他仓库位置重复
        long duplicateLocationCount = warehouseMapper.countByLocation(address, request.longitude(), request.latitude(), id);

        if (duplicateLocationCount > 0) {
            throw new BusinessException(ErrorCode.WAREHOUSE_LOCATION_DUPLICATE);
        }

        // 5. 构造本次更新的数据
        Warehouse warehouse = new Warehouse();
        warehouse.setId(id);
        warehouse.setName(name);
        warehouse.setAddress(address);
        warehouse.setLongitude(request.longitude());
        warehouse.setLatitude(request.latitude());
        warehouse.setRemark(request.remark());
        warehouse.setVersion(request.version());

        // 6. 更新，处理并发冲突
        try {
            int updatedRows = warehouseMapper.updateWarehouseInfo(warehouse);

            if (updatedRows != 1) {
                throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
            }
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.WAREHOUSE_LOCATION_DUPLICATE, e);
        }

        // 7. 查询更新后的完整记录
        return getWarehouseById(id);
    }

    // 分页
    public PageResponse<WarehouseResponse> getWarehousePage(String name, Boolean enabled, int page, int size) {

        // 1. 校验分页参数
        if (page<1) {
            throw new BusinessException(ErrorCode.PAGE_NUMBER_INVALID);
        }
        if (size<1 || size>100) {
            throw new BusinessException(ErrorCode.PAGE_SIZE_INVALID);
        }

        // 2. 规范化查询条件
        String keyword = name == null ? null : name.strip();

        // 3. 计算偏移量
        long offset = (page - 1L) * size;

        // 4. 查询总数和当前页
        long totalWarehouses = warehouseMapper.countByCondition(keyword, enabled);
        List<Warehouse> warehouses = warehouseMapper.selectPage(keyword, enabled, offset, size);

        // 5. 将实体转换为响应DTO
        List<WarehouseResponse> warehouseRecords = warehouses.stream().map(WarehouseResponse::from).toList();

        // 6. 计算总页数并返回
        long totalPages = totalWarehouses / size + (totalWarehouses % size == 0 ? 0 : 1);

        return new PageResponse<>(warehouseRecords, totalWarehouses, page, size, totalPages);

    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Warehouse updateWarehouseStatus(Long id, WarehouseStatusUpdateRequest request) {

        if (id == null || id<=0) {
            throw new BusinessException(ErrorCode.WAREHOUSE_ID_INVALID);
        }

        Warehouse warehouse = warehouseMapper.getWarehouseByIdForUpdate(id);

        if (warehouse == null) {
            throw new BusinessException(ErrorCode.WAREHOUSE_NOT_FOUND);
        }

        if (!warehouse.getVersion().equals(request.version())) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        if (Objects.equals(warehouse.getEnabled(), request.enabled())) {
            return warehouse;
        }

        if (request.enabled()
                && userMapper.countActivateWarehouseAdmins(id) < 1) {
            throw new BusinessException(ErrorCode.WAREHOUSE_ADMIN_REQUIRED);
        }

        int updatedRows = warehouseMapper.updateEnabled(
                id, request.enabled(), request.version()
        );

        if (updatedRows != 1) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        return getWarehouseById(id);
    }
}
