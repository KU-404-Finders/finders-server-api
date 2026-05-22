package com.finders.app.common.doc.schema;

import com.finders.common.dto.lostitem.LostItemSummaryResponse;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(name = "ApiResponseLostItemSummaryList", description = "ApiResponse<List<LostItemSummaryResponse>>")
public class ApiResponseLostItemSummaryListDoc {

    public boolean success;
    public String message;

    @ArraySchema(schema = @Schema(implementation = LostItemSummaryResponse.class))
    public List<LostItemSummaryResponse> data;

    public Object errors;
}
