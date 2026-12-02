package nl.michaelmetternich.brxm.markdownimport.rest;

public record ErrorResponse(int status, String code, String message, String field) {
}
