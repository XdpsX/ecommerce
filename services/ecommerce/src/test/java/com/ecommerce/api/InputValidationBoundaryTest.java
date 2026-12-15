package com.ecommerce.api;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.ecommerce.api.category.adapter.web.CategoryController;
import com.ecommerce.api.category.application.service.CategoryService;
import com.ecommerce.api.shared.error.GlobalExceptionHandler;
import com.ecommerce.api.shop.adapter.web.ShopController;
import com.ecommerce.api.shop.application.service.ShopService;
import com.ecommerce.api.variantoption.adapter.web.VariantOptionController;
import com.ecommerce.api.variantoption.application.service.VariantOptionService;

class InputValidationBoundaryTest {
    @Test
    void rejectsOversizedRepeatedSlugWithoutOverflowingValidation() throws Exception {
        CategoryService service = mock(CategoryService.class);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new CategoryController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mvc.perform(post("/api/admin/categories")
                        .principal(mock(JwtAuthenticationToken.class))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Valid name\",\"slug\":\"" + "a-".repeat(20_000) + "a\"}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    void rejectsInvalidCategoryUpdateStatusAtHttpBoundaryWithExistingValidationCode() throws Exception {
        CategoryService service = mock(CategoryService.class);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new CategoryController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mvc.perform(put("/api/admin/categories/749128cf-489d-4f23-8db3-7e6e50dfaa07")
                        .principal(mock(JwtAuthenticationToken.class))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"A valid name","slug":"valid-slug","status":"DISABLED","visibility":"PRIVATE","expectedVersion":0}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(service);
    }

    @Test
    void rejectsInvalidCategoryUpdateVisibilityAtHttpBoundaryWithExistingValidationCode() throws Exception {
        CategoryService service = mock(CategoryService.class);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new CategoryController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mvc.perform(put("/api/admin/categories/749128cf-489d-4f23-8db3-7e6e50dfaa07")
                        .principal(mock(JwtAuthenticationToken.class))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"A valid name","slug":"valid-slug","status":"ACTIVE","visibility":"HIDDEN","expectedVersion":0}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(service);
    }

    @Test
    void rejectsEmptyCategoryUpdateSlugAtHttpBoundaryWithExistingValidationCode() throws Exception {
        CategoryService service = mock(CategoryService.class);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new CategoryController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mvc.perform(put("/api/admin/categories/749128cf-489d-4f23-8db3-7e6e50dfaa07")
                        .principal(mock(JwtAuthenticationToken.class))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"A valid name","slug":"","status":"ACTIVE","visibility":"PRIVATE","expectedVersion":0}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(service);
    }

    @Test
    void keepsInvalidCategoryCreateStatusAtHttpBoundaryAsBadRequest() throws Exception {
        CategoryService service = mock(CategoryService.class);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new CategoryController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mvc.perform(post("/api/admin/categories")
                        .principal(mock(JwtAuthenticationToken.class))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Valid name","status":"DISABLED"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        verifyNoInteractions(service);
    }

    @Test
    void keepsInvalidCategoryUpdateImageActionAtHttpBoundaryAsBadRequest() throws Exception {
        CategoryService service = mock(CategoryService.class);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new CategoryController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mvc.perform(put("/api/admin/categories/749128cf-489d-4f23-8db3-7e6e50dfaa07")
                        .principal(mock(JwtAuthenticationToken.class))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"A valid name","slug":"valid-slug","imageAction":"INVALID","status":"ACTIVE","visibility":"PRIVATE","expectedVersion":0}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        verifyNoInteractions(service);
    }

    @Test
    void rejectsInvalidShopPageAtHttpBoundaryWithExistingBadRequestCode() throws Exception {
        ShopService service = mock(ShopService.class);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ShopController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mvc.perform(get("/api/admin/shops").param("page", "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        verifyNoInteractions(service);
    }

    @Test
    void rejectsInvalidShopBodyFieldsAtHttpBoundaryWithExistingBadRequestCode() throws Exception {
        ShopService service = mock(ShopService.class);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ShopController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mvc.perform(post("/api/admin/shops")
                        .principal(mock(JwtAuthenticationToken.class))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"ownerId":"749128cf-489d-4f23-8db3-7e6e50dfaa07","name":"Shop","slug":"not valid"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        verifyNoInteractions(service);
    }

    @Test
    void rejectsInvalidVariantOptionSortAtHttpBoundaryWithExistingValidationCode() throws Exception {
        VariantOptionService service = mock(VariantOptionService.class);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new VariantOptionController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mvc.perform(get("/api/admin/variant-options").param("sortBy", "createdAt;drop"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(service);
    }

    @Test
    void rejectsInvalidVariantOptionBodyFieldsAtHttpBoundaryWithExistingValidationCode() throws Exception {
        VariantOptionService service = mock(VariantOptionService.class);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new VariantOptionController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mvc.perform(post("/api/admin/variant-options")
                        .principal(mock(JwtAuthenticationToken.class))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"   ","code":"invalid-code"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(service);
    }
}
