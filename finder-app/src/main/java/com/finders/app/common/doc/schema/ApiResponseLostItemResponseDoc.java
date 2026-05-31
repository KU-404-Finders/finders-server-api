package com.finders.app.common.doc.schema;

import com.finders.common.dto.lostitem.LostItemResponse;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ApiResponseLostItemResponse", description = "ApiResponse<LostItemResponse>")
public class ApiResponseLostItemResponseDoc {

    public boolean success;
    public String message;

    @Schema(implementation = LostItemResponse.class)
    public LostItemResponse data;

    public Object errors;
}
