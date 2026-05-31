package com.finders.app.common.doc.schema;

import com.finders.common.dto.lostitem.LostItemCommentResponse;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(name = "ApiResponseLostItemCommentList", description = "ApiResponse<List<LostItemCommentResponse>>")
public class ApiResponseLostItemCommentListDoc {

    public boolean success;
    public String message;

    @ArraySchema(schema = @Schema(implementation = LostItemCommentResponse.class))
    public List<LostItemCommentResponse> data;

    public Object errors;
}