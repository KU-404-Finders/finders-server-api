package com.finders.app.common.doc.schema;

import com.finders.common.dto.founditem.FoundItemResponse;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ApiResponseFoundItemResponse", description = "ApiResponse<FoundItemResponse>")
public class ApiResponseFoundItemResponseDoc {

    public boolean success;
    public String message;

    @Schema(implementation = FoundItemResponse.class)
    public FoundItemResponse data;

    public Object errors;
}
