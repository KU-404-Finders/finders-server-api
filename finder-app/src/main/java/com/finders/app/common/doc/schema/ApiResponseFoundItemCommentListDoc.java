package com.finders.app.common.doc.schema;

import com.finders.common.dto.founditem.FoundItemCommentResponse;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(name = "ApiResponseFoundItemCommentList", description = "ApiResponse<List<FoundItemCommentResponse>>")
public class ApiResponseFoundItemCommentListDoc {

    public boolean success;
    public String message;

    @ArraySchema(schema = @Schema(implementation = FoundItemCommentResponse.class))
    public List<FoundItemCommentResponse> data;

    public Object errors;
}