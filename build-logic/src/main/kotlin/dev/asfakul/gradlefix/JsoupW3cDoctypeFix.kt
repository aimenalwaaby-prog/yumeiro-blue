package dev.asfakul.gradlefix

import com.android.build.api.instrumentation.AsmClassVisitorFactory
import com.android.build.api.instrumentation.ClassContext
import com.android.build.api.instrumentation.ClassData
import com.android.build.api.instrumentation.InstrumentationParameters
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes

/**
 * Item 59 ("Couldn't open this title — ... DocumentImpl.getUserDataMap(NodeImpl) on a null object reference").
 *
 * jsoup 1.24 (pinned for two security fixes) copies the page's `<!DOCTYPE>` into the W3C DOM it builds for
 * `selectXpath`: `doc.getImplementation().createDocumentType(...)` then `setUserData(...)` on that node. On Android the
 * built-in DOM (org.apache.harmony.xml.dom) creates a DocumentType with no owner document, so `setUserData` throws an
 * NPE. Every XPath query on a page with a doctype failed: extensions that use `selectXpath` could not open titles, and
 * our own Legado / JS sources returned nothing.
 *
 * The doctype carries nothing an XPath query can match, so the build replaces the body of
 * `W3CDom$W3CBuilder.appendDocumentType` with a plain return (the same thing jsoup itself does for a doctype it can't
 * represent). Nothing else in jsoup changes. Guarded by `JsoupXpathAndroidDeviceTest` on real emulators.
 */
abstract class JsoupW3cDoctypeFix : AsmClassVisitorFactory<InstrumentationParameters.None> {
  override fun createClassVisitor(classContext: ClassContext, nextClassVisitor: ClassVisitor): ClassVisitor =
    object : ClassVisitor(Opcodes.ASM9, nextClassVisitor) {
      override fun visitMethod(
        access: Int, name: String?, descriptor: String?, signature: String?, exceptions: Array<out String>?,
      ): MethodVisitor? {
        val mv = super.visitMethod(access, name, descriptor, signature, exceptions)
        if (name != "appendDocumentType" || descriptor != DESC) return mv
        // Write a new body (return) and drop the original instructions.
        mv?.visitCode()
        mv?.visitInsn(Opcodes.RETURN)
        mv?.visitMaxs(0, 2)
        mv?.visitEnd()
        return null
      }
    }

  override fun isInstrumentable(classData: ClassData): Boolean = classData.className == TARGET

  companion object {
    const val TARGET = "org.jsoup.helper.W3CDom\$W3CBuilder"
    const val DESC = "(Lorg/jsoup/nodes/DocumentType;)V"
  }
}
