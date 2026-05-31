package com.finders.app.common.doc.schema;

import com.finders.common.dto.founditem.FoundItemSummaryResponse;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(name = "ApiResponseFoundItemSummaryList", description = "ApiResponse<List<FoundItemSummaryResponse>>")
public class ApiResponseFoundItemSummaryListDoc {

    public boolean success;
    public String message;

    @ArraySchema(schema = @Schema(implementation = FoundItemSummaryResponse.class))
    public List<FoundItemSummaryResponse> data;

    public Object errors;
}
