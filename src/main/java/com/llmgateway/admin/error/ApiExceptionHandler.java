package com.llmgateway.admin.error;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.reactive.result.method.annotation.ResponseEntityExceptionHandler;

//this tells whenever exception occurs in restapi hand the exception to them if they handles such related exception
@RestControllerAdvice
//it handles good related exceptions
//this mostly hables spring related exception and onUnexpected fxn handles exception which r unexpected
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {
    private static final Logger log  = LoggerFactory.getLogger(ApiExceptionHandler.class);

    //it handles exception of type Exception and its subclass and related exception r passed to the method
    @ExceptionHandler(Exception.class);
//    ProblemDetail is a Spring class that represents an HTTP API error using the standardized RFC 9457 Problem Details format.
    ResponseEntity<ProblemDetail>onUnexpected (Exception e ){
        log.error("Unhandled Exception "+e);
        //we use a common api error structure so that we dont need to create seperate structure for other error status code and details
        ProblemDetail problem =
                ProblemDetail.forStatusAndDetail(
                        HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred.");
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }

}
