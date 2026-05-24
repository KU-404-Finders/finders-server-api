package com.finders.app.common.doc.schema;

import com.finders.common.dto.lostitem.LostItemCommentResponse;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ApiResponseLostItemComment", description = "ApiResponse<LostItemCommentResponse>")
public class ApiResponseLostItemCommentDoc {

    public boolean success;
    public String message;

    @Schema(implementation = LostItemCommentResponse.class)
    public LostItemCommentResponse data;

    public Object errors;
}