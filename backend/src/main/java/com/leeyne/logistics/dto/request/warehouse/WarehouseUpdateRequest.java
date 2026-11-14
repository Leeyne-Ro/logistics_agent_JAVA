package com.leeyne.logistics.dto.request.warehouse;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Min;

import java.math.BigDecimal;

@Schema(description = "修改仓库基础资料请求")
public record WarehouseUpdateRequest(

        @Schema(description = "仓库名称", example = "一号仓库")
        @NotBlank(message = "{warehouse.name.required}")
        @Size(max = 100, message = "{validation.text.max}")
        String name,

        @Schema(description = "仓库地址", example = "福建省福州市仓山区上下店路1001号")
        @NotBlank(message = "{warehouse.address.required}")
        @Size(max = 255, message = "{validation.text.max}")
        String address,

        @Schema(description = "GCJ-02经度", example = "101.66666")
        @NotNull(message = "{warehouse.longitude.required}")
        @DecimalMin(value = "-180", message = "{warehouse.longitude.min}")
        @DecimalMax(value = "180", message = "{warehouse.longitude.max}")
        @Digits(integer = 3, fraction = 7, message = "{warehouse.longitude.digits}")
        BigDecimal longitude,

        @Schema(description = "GCJ-02纬度", example = "24.666666")
        @NotNull(message = "{warehouse.latitude.required}")
        @DecimalMin(value = "-90", message = "{warehouse.latitude.min}")
        @DecimalMax(value = "90", message = "{warehouse.latitude.max}")
        @Digits(integer = 3, fraction = 7, message = "{warehouse.latitude.digits}")
        BigDecimal latitude,

        @Schema(description = "备注", example = "此处填写该仓库的备注，例如：SVVVVIP专属仓库")
        @Size(max = 500, message = "{validation.text.max}")
        String remark,

        @Schema(description = "详情查询取得的版本号，用于防止并发覆盖；版本过期返回409")
        @NotNull(message = "{validation.version.required}")
        @Min(value = 1, message = "{validation.version.min}")
        Integer version
) {
}
