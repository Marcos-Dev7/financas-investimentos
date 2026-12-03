package com.marcosdev7.financas.exceptions;

import com.marcosdev7.financas.dto.DadosErroMensagemDTO;
import com.marcosdev7.financas.dto.DadosErroValidacaoDTO;
import com.marcosdev7.openfinance.exception.PluggyIntegrationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.NoSuchElementException;

@RestControllerAdvice
public class TratamentoDeErros {

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<DadosErroMensagemDTO> tratarErro404(NoSuchElementException ex){
        return erroJson(HttpStatus.NOT_FOUND, "ID não encontrado");
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<DadosErroMensagemDTO> tratarRegraDeNegocio(IllegalArgumentException ex) {
        return erroJson(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<DadosErroMensagemDTO> tratarCredenciaisInvalidas(BadCredentialsException ex) {
        return erroJson(HttpStatus.UNAUTHORIZED, ex.getMessage());
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<DadosErroMensagemDTO> tratarAcessoNegado(AccessDeniedException ex) {
        return erroJson(HttpStatus.FORBIDDEN, ex.getMessage());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<String> tratarErro400() {
        return ResponseEntity.badRequest().body("O corpo da requisição e obrigatório");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity tratarErroValidacao(MethodArgumentNotValidException exception){
        var listaErros = exception.getFieldErrors().stream()
                .map(erro -> new DadosErroValidacaoDTO(erro.getField(), erro.getDefaultMessage())).toList();
        return ResponseEntity.badRequest().contentType(MediaType.APPLICATION_JSON).body(listaErros);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<DadosErroMensagemDTO> tratarParametroInvalido(MethodArgumentTypeMismatchException ex) {
        return erroJson(HttpStatus.BAD_REQUEST, "Parâmetro inválido na requisição");
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<DadosErroMensagemDTO> tratarErroDeRota(){
       return erroJson(HttpStatus.NOT_FOUND, "Rota não encontrada");
    }

    @ExceptionHandler(PluggyIntegrationException.class)
    public ResponseEntity<DadosErroMensagemDTO> tratarErroOpenFinance(PluggyIntegrationException ex) {
        return erroJson(HttpStatus.BAD_GATEWAY, ex.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<DadosErroMensagemDTO> tratarErroInterno(Exception ex) {
        return erroJson(HttpStatus.INTERNAL_SERVER_ERROR, "Erro interno ao processar a requisição");
    }

    private ResponseEntity<DadosErroMensagemDTO> erroJson(HttpStatus status, String mensagem) {
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new DadosErroMensagemDTO(mensagem));
    }
}
