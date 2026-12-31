package bml.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The Bitwig versions a hook, or a class of the mod's code, is for (loader 0.36.0-dev.30 or later).
 *
 * <pre>
 * &#64;ForVersions(from = "6.1")
 * &#64;Hook(target = SkslFileSystem.class, method = "getShaderSource", at = At.WRAP_RETURN)
 * public static String shader(&#64;Return String source, &#64;Arg(0) String name) { ... }
 * </pre>
 *
 * On a {@link Hook} method: on any other Bitwig version the loader leaves the hook out, and the rest
 * of the mod loads; on these versions the hook must apply, as any hook. Two hooks on the same place
 * can be alternatives: {@code before = "6.1"} on one, {@code from = "6.1"} on the other.
 *
 * <p>On a class of the mod's own (not the class holding the hooks): the Bitwig names that class uses
 * are needed only on these versions. Call into it only there, after checking
 * {@link Bml#forVersions(String, String)}; on other versions its names aren't translated.
 *
 * <p>{@code from} is the first version included, {@code before} the first version not included
 * (a release such as {@code "6.0.11"}, or a minor version such as {@code "6.1"}, which means 6.1.0).
 * Give at least one. The mod kit writes the range into the manifest ({@code bitwig_versions}) and
 * removes the annotation from the shipped class.
 */
@Retention(RetentionPolicy.CLASS)
@Target({ElementType.METHOD, ElementType.TYPE})
public @interface ForVersions {
    /** The first Bitwig version included, e.g. {@code "6.1"}. Empty: from the oldest. */
    String from() default "";

    /** The first Bitwig version not included, e.g. {@code "6.1"}. Empty: every later version. */
    String before() default "";
}
