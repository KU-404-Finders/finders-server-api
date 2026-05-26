package com.finders.app.common.doc.schema;

import com.finders.common.dto.user.MyFoundItemsResponse;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ApiResponseMyFoundItems", description = "ApiResponse<MyFoundItemsResponse>")
public class ApiResponseMyFoundItemsDoc {

    public boolean success;
    public String message;

    @Schema(implementation = MyFoundItemsResponse.class)
    public MyFoundItemsResponse data;

    public Object errors;
}