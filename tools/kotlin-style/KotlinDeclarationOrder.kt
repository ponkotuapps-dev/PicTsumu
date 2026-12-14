import org.jetbrains.kotlin.cli.jvm.compiler.EnvironmentConfigFiles
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.cli.registerExtensionStorage
import org.jetbrains.kotlin.com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.psi.KtAnonymousInitializer
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtDeclaration
import org.jetbrains.kotlin.psi.KtEnumEntry
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtObjectDeclaration
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtPsiFactory
import org.jetbrains.kotlin.psi.KtSecondaryConstructor
import org.jetbrains.kotlin.psi.KtTreeVisitorVoid
import org.jetbrains.kotlin.psi.KtTypeAlias
import java.nio.file.Files
import java.nio.file.Path
import kotlin.system.exitProcess

private const val FUNCTION_RANK = 3
private const val INITIALIZER_RANK = 4

/** Kotlin クラス内の宣言順序を検査する。 */
private fun rank(declaration: KtDeclaration): Int = when {
    // enum エントリは companion より前に置く必要がある。
    declaration is KtEnumEntry -> -1
    declaration is KtObjectDeclaration && declaration.isCompanion() -> 0
    declaration is KtClassOrObject || declaration is KtTypeAlias -> 1
    declaration is KtProperty -> 2
    declaration is KtNamedFunction || declaration is KtSecondaryConstructor -> FUNCTION_RANK
    declaration is KtAnonymousInitializer -> INITIALIZER_RANK
    else -> -1
}

/** 指定された Kotlin ソースを検査し、違反があれば終了コード 1 を返す。 */
@OptIn(CompilerConfiguration.Internals::class, org.jetbrains.kotlin.CoreEnvironmentDeprecation::class)
fun main(args: Array<String>) {
    val configuration = CompilerConfiguration().apply { registerExtensionStorage() }
    val disposable = Disposer.newDisposable()
    try {
        val environment = KotlinCoreEnvironment.createForProduction(
            disposable,
            configuration,
            EnvironmentConfigFiles.JVM_CONFIG_FILES,
        )
        val factory = KtPsiFactory(environment.project, false)
        val errors = mutableListOf<String>()
        val sources = args.flatMap { argument ->
            val root = java.io.File(argument)
            if (root.isDirectory) {
                root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
            } else {
                listOf(root)
            }
        }.sortedBy { it.path }
        for (sourceFile in sources) {
            val filename = sourceFile.path
            // PSI expects normalized line separators, including in Windows checkouts.
            val source = Files.readString(Path.of(filename)).replace("\r\n", "\n").replace('\r', '\n')
            val file = factory.createFile(source)
            file.accept(object : KtTreeVisitorVoid() {
                override fun visitClassOrObject(owner: KtClassOrObject) {
                    var previous = -1
                    var initializers = 0
                    for (declaration in owner.declarations) {
                        val current = rank(declaration)
                        if (current < 0) continue
                        if (current == INITIALIZER_RANK) initializers++
                        if (current < previous || initializers > 1) {
                            val line = source.substring(0, declaration.textRange.startOffset).count { it == '\n' } + 1
                            errors.add("$filename:$line: invalid member order in ${owner.name}")
                        }
                        previous = maxOf(previous, current)
                    }
                    super.visitClassOrObject(owner)
                }
            })
        }
        if (errors.isNotEmpty()) {
            errors.forEach(System.err::println)
            System.err.println("Expected: companion, nested types, properties, functions, one initializer.")
            exitProcess(1)
        }
        println("Kotlin declaration order: ${sources.size} files checked")
    } finally {
        Disposer.dispose(disposable)
    }
}
