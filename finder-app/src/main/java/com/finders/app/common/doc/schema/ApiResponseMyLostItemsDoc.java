package com.finders.app.common.doc.schema;

import com.finders.common.dto.user.MyLostItemsResponse;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ApiResponseMyLostItems", description = "ApiResponse<MyLostItemsResponse>")
public class ApiResponseMyLostItemsDoc {

    public boolean success;
    public String message;

    @Schema(implementation = MyLostItemsResponse.class)
    public MyLostItemsResponse data;

    public Object errors;
}