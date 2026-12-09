package com.jonatas.shortlinkfactory.web;

import java.net.URI;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import com.jonatas.shortlinkfactory.service.AliasDuplicadoException;
import com.jonatas.shortlinkfactory.service.LinkIndisponivelException;
import com.jonatas.shortlinkfactory.service.LinkNaoEncontradoException;
import com.jonatas.shortlinkfactory.service.RequisicaoInvalidaException;

/**
 * Converte exceções em respostas RFC 9457 (application/problem+json).
 * Estender {@link ResponseEntityExceptionHandler} faz com que erros do próprio Spring MVC
 * (JSON malformado, falha de @Valid, método não suportado) também saiam como ProblemDetail.
 *
 * <pre>
 * 400 RequisicaoInvalidaException (URL, alias ou parâmetro inválido)
 * 404 LinkNaoEncontradoException
 * 409 AliasDuplicadoException / violação de unicidade / conflito de concorrência
 * 410 LinkIndisponivelException (expirado ou limite de cliques atingido)
 * </pre>
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(RequisicaoInvalidaException.class)
    ProblemDetail requisicaoInvalida(RequisicaoInvalidaException e) {
        return problema(HttpStatus.BAD_REQUEST, "Requisição inválida", "requisicao-invalida", e.getMessage());
    }

    @ExceptionHandler(LinkNaoEncontradoException.class)
    ProblemDetail naoEncontrado(LinkNaoEncontradoException e) {
        return problema(HttpStatus.NOT_FOUND, "Link não encontrado", "link-nao-encontrado", e.getMessage());
    }

    @ExceptionHandler(AliasDuplicadoException.class)
    ProblemDetail aliasDuplicado(AliasDuplicadoException e) {
        return problema(HttpStatus.CONFLICT, "Alias já existe", "alias-duplicado", e.getMessage());
    }

    /** Duas criações simultâneas com o mesmo alias: a segunda esbarra na constraint única do banco. */
    @ExceptionHandler({DataIntegrityViolationException.class, ObjectOptimisticLockingFailureException.class})
    ProblemDetail conflito(RuntimeException e) {
        return problema(HttpStatus.CONFLICT, "Conflito", "conflito",
                "A operação conflitou com outra alteração simultânea. Tente novamente.");
    }

    @ExceptionHandler(LinkIndisponivelException.class)
    ProblemDetail indisponivel(LinkIndisponivelException e) {
        return problema(HttpStatus.GONE, "Link indisponível", "link-indisponivel", e.getMessage());
    }

    private static ProblemDetail problema(HttpStatus status, String titulo, String tipo, String detalhe) {
        ProblemDetail problema = ProblemDetail.forStatusAndDetail(status, detalhe);
        problema.setTitle(titulo);
        problema.setType(URI.create("urn:shortlinkfactory:erro:" + tipo));
        return problema;
    }
}
