package com.ecommerce.api.shared.error;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import jakarta.validation.ConstraintViolationException;

import org.springframework.beans.BeanInstantiationException;
import org.springframework.beans.TypeMismatchException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.transaction.TransactionTimedOutException;
import org.springframework.validation.method.MethodValidationException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.ecommerce.api.brand.application.exception.BrandError;
import com.ecommerce.api.category.application.exception.CategoryError;
import com.ecommerce.api.product.exception.ProductError;
import com.ecommerce.api.product.exception.SkuError;
import com.ecommerce.api.shop.application.exception.OwnerDelegationRejectedException;
import com.ecommerce.api.shop.application.exception.ShopError;
import com.ecommerce.api.variantoption.application.exception.VariantOptionError;

import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.exc.InvalidFormatException;

@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    @ExceptionHandler(BusinessException.class)
    ResponseEntity<Object> business(BusinessException exception, WebRequest request) {
        HttpStatus status = switch (exception.error().category()) {
            case BAD_REQUEST -> HttpStatus.BAD_REQUEST;
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case CONFLICT -> HttpStatus.CONFLICT;
            case UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
        };
        if (status.is5xxServerError()) {
            log.warn("API operation unavailable: path={}, code={}", path(request), exception.code());
        } else {
            log.debug("API operation rejected: path={}, code={}", path(request), exception.code());
        }
        return response(
                ApiProblems.create(status, exception.code(), exception.getMessage(), path(request)), new HttpHeaders());
    }

    @ExceptionHandler(MediaDependencyException.class)
    ResponseEntity<Object> mediaDependency(MediaDependencyException exception, WebRequest request) {
        return response(
                ApiProblems.create(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "MEDIA_UNAVAILABLE",
                        "Image verification is temporarily unavailable.",
                        path(request)),
                new HttpHeaders());
    }

    @ExceptionHandler(OwnerDelegationRejectedException.class)
    ResponseEntity<Object> ownerDelegationRejected(OwnerDelegationRejectedException exception, WebRequest request) {
        boolean unauthenticated = exception.reason() == OwnerDelegationRejectedException.Reason.UNAUTHENTICATED;
        HttpStatus status = unauthenticated ? HttpStatus.UNAUTHORIZED : HttpStatus.FORBIDDEN;
        HttpHeaders headers = new HttpHeaders();
        if (!unauthenticated) headers.set("WWW-Authenticate", "Bearer error=\"insufficient_scope\"");
        return response(ApiProblems.generic(status, path(request)), headers);
    }

    @ExceptionHandler({DataIntegrityViolationException.class, ObjectOptimisticLockingFailureException.class})
    ResponseEntity<Object> persistenceConflict(RuntimeException exception, WebRequest request) {
        String requestPath = path(request);
        if (isInventoryOrOrderPath(requestPath)) {
            logUnexpected(exception, request);
            return response(ApiProblems.generic(HttpStatus.INTERNAL_SERVER_ERROR, requestPath), new HttpHeaders());
        }
        boolean categoryPath = requestPath.contains("/api/admin/categories");
        boolean brandPath = requestPath.contains("/api/admin/brands");
        boolean productPath = requestPath.matches("/api/shops/[0-9a-fA-F-]{36}/products(?:/.*)?");
        boolean variantOptionPath = requestPath.contains("/api/admin/variant-options");
        boolean shopPath =
                requestPath.contains("/api/admin/shops") || (requestPath.startsWith("/api/shops") && !productPath);
        if (!categoryPath && !brandPath && !productPath && !variantOptionPath && !shopPath) throw exception;
        String code;
        if (exception instanceof ObjectOptimisticLockingFailureException) {
            code = categoryPath
                    ? CategoryError.CATEGORY_VERSION_CONFLICT.code()
                    : productPath
                            ? ProductError.PRODUCT_VERSION_CONFLICT.code()
                            : brandPath
                                    ? BrandError.BRAND_VERSION_CONFLICT.code()
                                    : variantOptionPath
                                            ? VariantOptionError.VARIANT_OPTION_VERSION_CONFLICT.code()
                                            : ShopError.SHOP_VERSION_CONFLICT.code();
        } else {
            String constraint = constraintName(exception);
            if (categoryPath && constraint.equals("categories_slug_unique")) {
                code = CategoryError.CATEGORY_SLUG_CONFLICT.code();
            } else if (categoryPath && constraint.equals("products_category_fk")) {
                code = CategoryError.CATEGORY_IN_USE.code();
            } else if (categoryPath && constraint.equals("categories_sibling_order_unique")) {
                code = CategoryError.CATEGORY_STRUCTURE_CONFLICT.code();
            } else if (brandPath && constraint.equals("brands_name_unique")) {
                code = BrandError.BRAND_NAME_CONFLICT.code();
            } else if (brandPath && constraint.equals("brands_slug_unique")) {
                code = BrandError.BRAND_SLUG_CONFLICT.code();
            } else if (brandPath && constraint.equals("products_brand_fk")) {
                code = BrandError.BRAND_IN_USE.code();
            } else if (productPath && constraint.equals("products_shop_slug_unique")) {
                code = ProductError.PRODUCT_SLUG_CONFLICT.code();
            } else if (productPath && constraint.equals("products_category_fk")) {
                code = CategoryError.CATEGORY_NOT_ASSIGNABLE.code();
            } else if (productPath && constraint.equals("products_brand_fk")) {
                code = BrandError.BRAND_NOT_ASSIGNABLE.code();
            } else if (productPath && constraint.equals("skus_shop_code_unique")) {
                code = SkuError.SKU_CODE_CONFLICT.code();
            } else if (productPath && constraint.equals("skus_product_combination_unique")) {
                code = SkuError.SKU_COMBINATION_EXISTS.code();
            } else if (productPath && constraint.equals("skus_active_price_required")) {
                code = SkuError.SKU_PRICE_REQUIRED.code();
            } else if (variantOptionPath && constraint.equals("variant_options_code_unique")) {
                code = VariantOptionError.VARIANT_OPTION_CODE_CONFLICT.code();
            } else if (variantOptionPath && constraint.equals("variant_options_name_unique")) {
                code = VariantOptionError.VARIANT_OPTION_NAME_CONFLICT.code();
            } else if (variantOptionPath && constraint.equals("variant_option_values_code_unique")) {
                code = VariantOptionError.VARIANT_VALUE_CODE_CONFLICT.code();
            } else if (variantOptionPath && constraint.equals("variant_option_values_name_unique")) {
                code = VariantOptionError.VARIANT_VALUE_NAME_CONFLICT.code();
            } else if (variantOptionPath && constraint.equals("variant_option_values_position_unique")) {
                code = "VALIDATION_FAILED";
            } else if (shopPath && constraint.equals("shops_slug_unique")) {
                code = ShopError.SHOP_SLUG_CONFLICT.code();
            } else {
                logUnexpected(exception, request);
                return response(
                        ApiProblems.generic(HttpStatus.INTERNAL_SERVER_ERROR, path(request)), new HttpHeaders());
            }
        }
        ProblemDetail problem = ApiProblems.create(
                "VALIDATION_FAILED".equals(code) ? HttpStatus.BAD_REQUEST : HttpStatus.CONFLICT,
                code,
                shopPath
                        ? "The Shop conflicts with a concurrent or existing value."
                        : productPath
                                ? "The Product conflicts with a concurrent or existing value."
                                : variantOptionPath
                                        ? "The Variant Option conflicts with a concurrent or existing value."
                                        : brandPath
                                                ? "The Brand conflicts with a concurrent or existing value."
                                                : "The category conflicts with a concurrent or existing value.",
                path(request));
        return response(problem, new HttpHeaders());
    }

    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<Object> persistenceFailure(DataAccessException exception, WebRequest request) {
        if (hasContentionSqlState(exception)) {
            return response(
                    ApiProblems.create(
                            HttpStatus.SERVICE_UNAVAILABLE,
                            CommonError.WRITE_CONTENTION.code(),
                            "A concurrent write is temporarily holding required data.",
                            path(request)),
                    new HttpHeaders());
        }
        logUnexpected(exception, request);
        return response(ApiProblems.generic(HttpStatus.INTERNAL_SERVER_ERROR, path(request)), new HttpHeaders());
    }

    private static boolean hasContentionSqlState(Throwable exception) {
        for (Throwable current = exception; current != null; current = current.getCause()) {
            if (current instanceof java.sql.SQLException sql) {
                String state = sql.getSQLState();
                if ("40P01".equals(state) || "55P03".equals(state) || "57014".equals(state)) return true;
            }
        }
        return false;
    }

    private static String constraintName(Throwable exception) {
        Throwable current = exception;
        while (current != null) {
            if (current instanceof org.hibernate.exception.ConstraintViolationException violation) {
                return violation.getConstraintName() == null ? "unknown" : violation.getConstraintName();
            }
            if (current instanceof java.sql.SQLException sqlException) {
                java.util.regex.Matcher matcher = java.util.regex.Pattern.compile(
                                "constraint [\\\"']([^\\\"']+)[\\\"']")
                        .matcher(sqlException.getMessage() == null ? "" : sqlException.getMessage());
                if (matcher.find()) return matcher.group(1);
            }
            current = current.getCause();
        }
        return "unknown";
    }

    @ExceptionHandler(BadCredentialsException.class)
    ResponseEntity<Object> unauthorized(BadCredentialsException exception, WebRequest request) {
        return response(ApiProblems.generic(HttpStatus.UNAUTHORIZED, path(request)), new HttpHeaders());
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<Object> forbidden(AccessDeniedException exception, WebRequest request) {
        if (!isApi(request)) throw exception;
        return response(ApiProblems.generic(HttpStatus.FORBIDDEN, path(request)), new HttpHeaders());
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Object> unexpected(Exception exception, WebRequest request) throws Exception {
        if (!isApi(request)) throw exception;
        if (isInventoryOrOrderPath(path(request))) {
            if (hasContentionSqlState(exception) || exception instanceof TransactionTimedOutException) {
                return business(new BusinessException(CommonError.WRITE_CONTENTION), request);
            }
            if (exception instanceof HttpMessageNotReadableException
                    || exception instanceof TypeMismatchException
                    || exception instanceof BeanInstantiationException bean
                            && bean.getCause() instanceof IllegalArgumentException) {
                return business(new BusinessException(CommonError.VALIDATION_FAILED), request);
            }
        }
        if (path(request).matches("/api/shops/[0-9a-fA-F-]{36}/products(?:/.*)?") && isOptimisticFailure(exception)) {
            return response(
                    ApiProblems.create(
                            HttpStatus.CONFLICT,
                            ProductError.PRODUCT_VERSION_CONFLICT.code(),
                            "The Product has changed.",
                            path(request)),
                    new HttpHeaders());
        }
        if (path(request).contains("/api/admin/brands") && isOptimisticFailure(exception)) {
            return response(
                    ApiProblems.create(
                            HttpStatus.CONFLICT,
                            BrandError.BRAND_VERSION_CONFLICT.code(),
                            "The Brand has changed.",
                            path(request)),
                    new HttpHeaders());
        }
        if (path(request).contains("/api/admin/variant-options") && isOptimisticFailure(exception)) {
            return response(
                    ApiProblems.create(
                            HttpStatus.CONFLICT,
                            VariantOptionError.VARIANT_OPTION_VERSION_CONFLICT.code(),
                            "The Variant Option has changed.",
                            path(request)),
                    new HttpHeaders());
        }
        if (exception instanceof HttpMessageNotReadableException
                && ((path(request).startsWith("/api/admin/variant-options") && invalidEnumValue(exception))
                        || isCategoryUpdateEnumValidationError(exception, request)
                        || isInvalidProductText(exception, request))) {
            return response(
                    ApiProblems.create(
                            HttpStatus.BAD_REQUEST,
                            CommonError.VALIDATION_FAILED.code(),
                            "Some fields are invalid.",
                            path(request)),
                    new HttpHeaders());
        }
        if (exception instanceof ErrorResponse error) {
            return response(
                    ApiProblems.generic(HttpStatus.valueOf(error.getStatusCode().value()), path(request)),
                    error.getHeaders());
        }
        if (exception instanceof TypeMismatchException mismatch) {
            if (isVariantStatusMismatch(mismatch, request)) {
                return response(
                        ApiProblems.create(
                                HttpStatus.BAD_REQUEST,
                                CommonError.VALIDATION_FAILED.code(),
                                "The Variant Option status is invalid.",
                                path(request)),
                        new HttpHeaders());
            }
            return response(ApiProblems.generic(HttpStatus.BAD_REQUEST, path(request)), new HttpHeaders());
        }
        if (exception instanceof HttpMessageNotReadableException) {
            return response(ApiProblems.generic(HttpStatus.BAD_REQUEST, path(request)), new HttpHeaders());
        }
        logUnexpected(exception, request);
        return response(ApiProblems.generic(HttpStatus.INTERNAL_SERVER_ERROR, path(request)), new HttpHeaders());
    }

    private static boolean isInvalidProductText(Throwable exception, WebRequest request) {
        if (!path(request).matches("/api/shops/[0-9a-fA-F-]{36}/products(?:/.*)?")) return false;
        for (Throwable current = exception; current != null; current = current.getCause()) {
            if (current instanceof IllegalArgumentException && "Invalid Product text.".equals(current.getMessage()))
                return true;
        }
        return false;
    }

    private static boolean isOptimisticFailure(Throwable exception) {
        Throwable current = exception;
        while (current != null) {
            String failureType = current.getClass().getSimpleName();
            if (current instanceof ObjectOptimisticLockingFailureException
                    || current instanceof org.hibernate.StaleObjectStateException
                    || failureType.equals("OptimisticLockException")
                    || failureType.equals("OptimisticEntityLockException")) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private static void logUnexpected(Throwable exception, WebRequest request) {
        // Log diagnostic locations, excluding exception messages that may contain SQL or user input.
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            log.error(
                    "Unexpected API failure: path={}, type={}, stack={}",
                    path(request),
                    cause.getClass().getName(),
                    Arrays.toString(cause.getStackTrace()));
        }
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Object> validation(MethodArgumentNotValidException exception, WebRequest request) throws Exception {
        if (!isApi(request)) throw exception;
        boolean body = exception
                .getParameter()
                .hasParameterAnnotation(org.springframework.web.bind.annotation.RequestBody.class);
        ProblemDetail problem = ApiProblems.create(
                HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Some fields are invalid.", path(request));
        List<Map<String, String>> errors = Stream.concat(
                        exception.getBindingResult().getFieldErrors().stream()
                                .map(error -> Map.of(
                                        "location",
                                        body ? "body" : "query",
                                        body ? "pointer" : "name",
                                        body ? pointer(path(request), error.getField()) : error.getField(),
                                        "code",
                                        constraintCode(error.getCode()),
                                        "message",
                                        constraintMessage(error.getCode()))),
                        exception.getBindingResult().getGlobalErrors().stream()
                                .map(error -> Map.of(
                                        "location",
                                        body ? "body" : "query",
                                        body ? "pointer" : "name",
                                        "",
                                        "code",
                                        constraintCode(error.getCode()),
                                        "message",
                                        constraintMessage(error.getCode()))))
                .toList();
        problem.setProperty("errors", errors);
        if (legacyBadRequest(path(request), body, exception.getBindingResult().getFieldErrors())) {
            problem.setProperty("code", "BAD_REQUEST");
        }
        // Preserve Brand's existing BAD_REQUEST code except for its version-field validation.
        if (path(request).startsWith("/api/admin/brands")
                && exception
                        .getBindingResult()
                        .getFieldErrors("expectedVersion")
                        .isEmpty()) {
            problem.setProperty("code", "BAD_REQUEST");
        }
        return response(problem, new HttpHeaders());
    }

    @ExceptionHandler({HandlerMethodValidationException.class, MethodValidationException.class})
    ResponseEntity<Object> methodValidation(Exception exception, WebRequest request) {
        if (!isApi(request)) throw new IllegalStateException("Method validation outside API.", exception);
        return response(
                ApiProblems.create(
                        HttpStatus.BAD_REQUEST,
                        isLegacyBadRequestQuery(path(request)) ? "BAD_REQUEST" : "VALIDATION_FAILED",
                        "Some query parameters are invalid.",
                        path(request)),
                new HttpHeaders());
    }

    private static boolean legacyBadRequest(
            String path, boolean body, List<org.springframework.validation.FieldError> errors) {
        if (!body) return isLegacyBadRequestQuery(path);
        if (isShopPath(path)) {
            return errors.stream().anyMatch(error -> switch (error.getCode()) {
                case "CodePointLength", "Pattern", "Size" -> true;
                default -> false;
            });
        }
        if (!path.startsWith("/api/admin/categories")) return false;
        boolean blankSlug = errors.stream()
                .anyMatch(error -> error.getField().equals("slug") && "NotBlank".equals(error.getCode()));
        return errors.stream()
                .anyMatch(error -> error.getField().equals("imageAction")
                        || (error.getField().equals("slug") && "Pattern".equals(error.getCode()) && !blankSlug)
                        || error.getField().matches("(?:expectedVersions|moves|orders|orderedIds)\\[.*"));
    }

    private static boolean isLegacyBadRequestQuery(String path) {
        return (path.startsWith("/api/admin/categories") && !path.contains("/slug-suggestion")) || isShopPath(path);
    }

    private static boolean isShopPath(String path) {
        return path.startsWith("/api/admin/shops") || (path.startsWith("/api/shops") && !isInventoryOrOrderPath(path));
    }

    private static boolean isInventoryOrOrderPath(String path) {
        return path.matches("/api/shops/[^/]+/(?:inventory|orders|after-sales)(?:/.*)?")
                || path.matches("/api/customer/(?:shops/[^/]+/)?orders(?:/.*)?");
    }

    private static boolean isCategoryUpdateEnumValidationError(Throwable exception, WebRequest request) {
        if (!(request instanceof ServletWebRequest servletRequest)
                || !"PUT".equals(servletRequest.getRequest().getMethod())
                || !path(request).matches("/api/admin/categories/[0-9a-fA-F-]{36}")) return false;
        boolean updateEnumField = false;
        for (Throwable current = exception; current != null; current = current.getCause()) {
            if (current instanceof DatabindException mapping
                    && mapping.getPath().stream()
                            .anyMatch(reference -> "status".equals(reference.getPropertyName())
                                    || "visibility".equals(reference.getPropertyName()))) {
                updateEnumField = true;
                break;
            }
        }
        return updateEnumField && invalidEnumValue(exception);
    }

    private static boolean isVariantStatusMismatch(TypeMismatchException exception, WebRequest request) {
        return path(request).startsWith("/api/admin/variant-options")
                && exception instanceof MethodArgumentTypeMismatchException mismatch
                && "status".equals(mismatch.getName());
    }

    private static boolean invalidEnumValue(Throwable exception) {
        for (Throwable current = exception; current != null; current = current.getCause()) {
            if (current instanceof InvalidFormatException invalid
                    && invalid.getTargetType().isEnum()) return true;
            if (current instanceof IllegalArgumentException illegal
                    && illegal.getMessage() != null
                    && illegal.getMessage().startsWith("No enum constant ")) return true;
        }
        return false;
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<Object> constraintValidation(ConstraintViolationException exception, WebRequest request) {
        if (!path(request).contains("/api/admin/categories/slug-suggestion")) {
            return response(ApiProblems.generic(HttpStatus.BAD_REQUEST, path(request)), new HttpHeaders());
        }
        List<Map<String, String>> errors = new java.util.ArrayList<>();
        exception.getConstraintViolations().forEach(violation -> {
            String name = "name";
            for (var node : violation.getPropertyPath()) name = node.getName();
            errors.add(Map.of(
                    "location", "query",
                    "name", name,
                    "code", "INVALID_VALUE",
                    "message", "The query parameter is invalid."));
        });
        ProblemDetail problem = ApiProblems.create(
                HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Some query parameters are invalid.", path(request));
        problem.setProperty("errors", errors);
        return response(problem, new HttpHeaders());
    }

    private static boolean isApi(WebRequest request) {
        var servletRequest = ((ServletWebRequest) request).getRequest();
        String path = servletRequest
                .getRequestURI()
                .substring(servletRequest.getContextPath().length());
        return path.equals("/api") || path.startsWith("/api/");
    }

    private static String path(WebRequest request) {
        return ((ServletWebRequest) request).getRequest().getRequestURI();
    }

    private static ResponseEntity<Object> response(ProblemDetail problem, HttpHeaders original) {
        HttpHeaders headers = new HttpHeaders();
        headers.putAll(original);
        headers.setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        headers.setCacheControl("no-store");
        if (problem.getStatus() == 401) headers.set("WWW-Authenticate", "Bearer");
        return new ResponseEntity<>(problem, headers, problem.getStatus());
    }

    private static String pointer(String path, String field) {
        if (path.matches("/api/customer/shops/[^/]+/orders") && field.startsWith("placement.")) {
            field = field.substring("placement.".length());
        }
        return "/"
                + field.replace("[]", "")
                        .replace("~", "~0")
                        .replace("/", "~1")
                        .replaceAll("\\[([^]]*)\\]", "/$1")
                        .replace('.', '/');
    }

    private static String constraintCode(String constraint) {
        return switch (constraint == null ? "" : constraint) {
            case "NotBlank", "NotNull" -> "REQUIRED";
            case "Size", "CodePointLength" -> "INVALID_SIZE";
            default -> "INVALID_VALUE";
        };
    }

    private static String constraintMessage(String constraint) {
        return switch (constraintCode(constraint)) {
            case "REQUIRED" -> "A value is required.";
            case "INVALID_SIZE" -> "The value has an invalid size.";
            default -> "The value is invalid.";
        };
    }
}
