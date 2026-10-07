package com.finders.external.ai;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import java.util.Arrays;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class HttpAiInferenceClientTest {
    AiProperties p; HttpAiInferenceClient client; MockRestServiceServer server;
    @BeforeEach void setup() {
        p=new AiProperties();
        var builder=RestClient.builder().baseUrl("http://ai.internal");
        server=MockRestServiceServer.bindTo(builder).build(); client=new HttpAiInferenceClient(builder.build(),p);
    }
    @Test void sendsExactInputAndPreservesEntitiesAndTags() {
        server.expect(requestTo("http://ai.internal/v1/attributes/text"))
                .andExpect(content().string("{\"texts\":[\"검정 지갑\\n가죽\"]}"))
                .andRespond(withSuccess(text(),MediaType.APPLICATION_JSON));
        var result=client.extractAttributes("검정 지갑\n가죽").orElseThrow();
        assertThat(result.rawEntities()).hasSize(1);
        assertThat(result.normalizedTags()).containsExactly(new TextAttributesResult.Tag("color","black"));
        server.verify();
    }
    @Test void codePointSpansSupportEmojiBeforeEntities() {
        server.expect(requestTo("http://ai.internal/v1/attributes/text"))
                .andRespond(withSuccess(text().replace("\"start\":0,\"end\":2","\"start\":1,\"end\":3"),MediaType.APPLICATION_JSON));
        assertThat(client.extractAttributes("😀검정 지갑").orElseThrow().rawEntities().getFirst().text()).isEqualTo("검정");
    }
    @Test void emptyExtractionIsValidSuccess() {
        String response=text().replace(entity(),"").replace(tag(),"");
        server.expect(requestTo("http://ai.internal/v1/attributes/text")).andRespond(withSuccess(response,MediaType.APPLICATION_JSON));
        assertThat(client.extractAttributes("분실").orElseThrow().normalizedTags()).isEmpty();
    }
    @ParameterizedTest @ValueSource(strings={"model","revision","schema","normalization","input","span","confidence","unknown","blank","duplicate"})
    void rejectsMalformedTextOrPipeline(String fault) {
        String value=switch(fault){case "model"->p.getTextModel();case "revision"->p.getTextRevision();
            case "schema"->p.getTextSchemaVersion();case "normalization"->p.getTextNormalizationVersion();
            case "input"->p.getTextInputVersion();default->null;};
        String response=text(); if(value!=null) response=response.replace(value,"old");
        response=switch(fault){case "span"->response.replace("\"end\":2","\"end\":3");
            case "confidence"->response.replace("0.9","2.0");
            case "unknown"->response.replace("\"attribute\":\"color\"","\"attribute\":\"location\"");
            case "blank"->response.replace("black"," ");case "duplicate"->response.replace(tag(),tag()+","+tag());default->response;};
        server.expect(requestTo("http://ai.internal/v1/attributes/text")).andRespond(withSuccess(response,MediaType.APPLICATION_JSON));
        assertThatThrownBy(()->client.extractAttributes("검정 지갑\n가죽")).isInstanceOf(AiInferenceException.class);
    }
    @Test void postsMultipartFileWithSnakeCaseDinoMetadata() {
        server.expect(requestTo("http://ai.internal/v1/embeddings/image"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.MULTIPART_FORM_DATA))
                .andExpect(request -> assertThat(((org.springframework.mock.http.client.MockClientHttpRequest)request).getBodyAsString()).contains("name=\"file\""))
                .andRespond(withSuccess(image(768,"1"),MediaType.APPLICATION_JSON));
        assertThat(client.embedImage(new byte[]{1},"image/png").orElseThrow().vector()).hasSize(768);
        server.verify();
    }
    @ParameterizedTest @ValueSource(strings={"dimension","zero","norm","null","huge","encoding"})
    void rejectsMalformedImage(String fault) {
        String first=switch(fault){case "zero"->"0";case "norm"->"2";case "null"->"null";case "huge"->"1e308";default->"1";};
        String response=image(fault.equals("dimension")?767:768,first);
        if(fault.equals("encoding")) response=response.replace(p.getImageEncodingVersion(),"old");
        server.expect(requestTo("http://ai.internal/v1/embeddings/image")).andRespond(withSuccess(response,MediaType.APPLICATION_JSON));
        assertThatThrownBy(()->client.embedImage(new byte[]{1},"image/png")).isInstanceOf(AiInferenceException.class);
    }
    @Test void unavailableServiceNeverCreatesFakeFeatures() {
        server.expect(requestTo("http://ai.internal/v1/attributes/text")).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        assertThatThrownBy(()->client.extractAttributes("검정")).isInstanceOf(AiInferenceException.class).hasMessageContaining("503");
        var disabled=new AiClientConfig().disabledAiInferenceClient();
        assertThat(disabled.isAvailable()).isFalse();assertThat(disabled.extractAttributes("검정")).isEmpty();
        assertThat(disabled.embedImage(new byte[]{1},"image/png")).isEmpty();
    }
    String entity(){return "{\"label\":\"color\",\"text\":\"검정\",\"start\":0,\"end\":2,\"confidence\":0.9}";}
    String tag(){return "{\"attribute\":\"color\",\"value\":\"black\"}";}
    String text(){return "{\"model\":\""+p.getTextModel()+"\",\"revision\":\""+p.getTextRevision()+"\",\"schema_version\":\""+p.getTextSchemaVersion()
        +"\",\"normalization_version\":\""+p.getTextNormalizationVersion()+"\",\"input_version\":\""+p.getTextInputVersion()
        +"\",\"results\":[{\"raw_entities\":["+entity()+"],\"normalized_tags\":["+tag()+"]}]}";}
    String image(int dimension,String first){String[] values=new String[768];Arrays.fill(values,"0");values[0]=first;
        return "{\"model\":\""+p.getImageModel()+"\",\"revision\":\""+p.getImageRevision()+"\",\"encoding_version\":\""+p.getImageEncodingVersion()
        +"\",\"dimension\":"+dimension+",\"embedding\":["+String.join(",",values)+"]}";}
}
