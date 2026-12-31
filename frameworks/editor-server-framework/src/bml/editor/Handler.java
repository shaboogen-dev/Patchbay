package bml.editor;

/**
 * Answers one route. Whatever it throws is logged and answered with 500 and the exception's message.
 */
@FunctionalInterface
public interface Handler {
    Reply handle(Request request) throws Exception;
}
