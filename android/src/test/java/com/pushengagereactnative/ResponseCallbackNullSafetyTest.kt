package com.pushengagereactnative

import com.facebook.react.bridge.Promise
import com.pushengage.pushengage.Callbacks.PushEngageResponseCallback
import java.io.File
import java.lang.reflect.Proxy
import java.util.jar.JarFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * PushEngageResponseCallback is a Java interface with no nullability
 * annotations, and the native SDK does pass nulls: response.body() is null
 * for HTTP 204/205 or a JSON `null` body, and Throwable.getMessage() can be
 * null. A Kotlin override that declares non-null parameters compiles in a
 * null check that throws on Retrofit's main-thread callback and kills the
 * host app. This test finds every compiled callback object in the module
 * (including ones nested inside another callback) and calls it with nulls.
 */
class ResponseCallbackNullSafetyTest {

    private val prefix = PushengageReactNativeModule::class.java.name

    // Lists the module's compiled nested classes from the class output
    // directory instead of guessing compiler-generated names, so a callback
    // inside a lambda (subscribe's Handler.post compiles to `$subscribe$1$1`
    // with no `$subscribe$1`) cannot be missed.
    private fun callbackClasses(): List<Class<*>> {
        val module = PushengageReactNativeModule::class.java
        val pkgPath = module.`package`.name.replace('.', '/')
        val prefixPath = "$pkgPath/${module.simpleName}$"
        val location = File(module.protectionDomain.codeSource.location.toURI())
        // AGP may put the module's classes on the test classpath as a jar or a directory.
        val entries: List<String> = if (location.isDirectory) {
            File(location, pkgPath).listFiles().orEmpty().map { "$pkgPath/${it.name}" }
        } else {
            JarFile(location).use { jar -> jar.entries().toList().map { it.name } }
        }
        return entries
            .filter { it.startsWith(prefixPath) && it.endsWith(".class") }
            .map { Class.forName(it.removeSuffix(".class").replace('/', '.')) }
            .filter { PushEngageResponseCallback::class.java.isAssignableFrom(it) }
    }

    private class Rejection(val code: String?, val message: String?)

    // A Promise that records reject(code, message, ...) calls; resolve is a no-op.
    private fun recordingPromise(rejections: MutableList<Rejection>): Promise =
        Proxy.newProxyInstance(Promise::class.java.classLoader, arrayOf(Promise::class.java)) { _, method, args ->
            if (method.name == "reject" && args != null && args.size >= 2 && args[0] is String?) {
                rejections.add(Rejection(args[0] as String?, args[1] as? String))
            }
            null
        } as Promise

    // Captured values are the promise, the module itself (null is fine for
    // these paths), or primitives such as automatedNotification's status.
    private fun instantiate(cls: Class<*>, promise: Promise? = null): PushEngageResponseCallback {
        val ctor = cls.declaredConstructors.single()
        ctor.isAccessible = true
        val args = ctor.parameterTypes.map { type ->
            when (type) {
                java.lang.Boolean.TYPE -> false
                Integer.TYPE -> 0
                java.lang.Double.TYPE -> 0.0
                java.lang.Long.TYPE -> 0L
                Promise::class.java -> promise
                else -> null
            }
        }
        return ctor.newInstance(*args.toTypedArray()) as PushEngageResponseCallback
    }

    // Update the count when adding or removing a callback in the module.
    @Test
    fun findsEveryModuleCallback() {
        assertEquals(
            "PushEngageResponseCallback objects in PushengageReactNativeModule",
            23,
            callbackClasses().size
        )
    }

    @Test
    fun everyCallback_acceptsNullsFromTheNativeSdk() {
        for (cls in callbackClasses()) {
            val callback = instantiate(cls)
            try {
                callback.onSuccess(null)
                callback.onFailure(null, null)
                callback.onFailure(400, null)
            } catch (e: NullPointerException) {
                fail("${cls.name.removePrefix(prefix)} threw on a null argument: $e")
            }
        }
    }

    // When the native SDK reports a failure without a code or message, every
    // callback must still reject with a real code and message (FAILURE and
    // iOS's message where iOS uses them), never the string "null".
    @Test
    fun everyCallback_rejectsNullCodeFailuresWithACodeAndMessage() {
        for (cls in callbackClasses()) {
            val rejections = mutableListOf<Rejection>()
            instantiate(cls, recordingPromise(rejections)).onFailure(null, null)
            val name = cls.name.removePrefix(prefix)
            assertEquals("$name should reject once", 1, rejections.size)
            val r = rejections.single()
            assertTrue("$name rejected with code ${r.code}", !r.code.isNullOrEmpty() && r.code != "null")
            assertTrue("$name rejected without a message", !r.message.isNullOrEmpty())
        }
    }
}
