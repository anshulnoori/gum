package com.anshulnoori.gum.ksp

import com.google.devtools.ksp.getAllSuperTypes
import com.google.devtools.ksp.processing.CodeGenerator
import com.google.devtools.ksp.processing.Dependencies
import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.processing.Resolver
import com.google.devtools.ksp.processing.SymbolProcessor
import com.google.devtools.ksp.processing.SymbolProcessorEnvironment
import com.google.devtools.ksp.processing.SymbolProcessorProvider
import com.google.devtools.ksp.symbol.ClassKind
import com.google.devtools.ksp.symbol.KSAnnotated
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.Modifier
import com.squareup.kotlinpoet.AnnotationSpec
import com.squareup.kotlinpoet.ClassName
import com.squareup.kotlinpoet.CodeBlock
import com.squareup.kotlinpoet.FileSpec
import com.squareup.kotlinpoet.FunSpec
import com.squareup.kotlinpoet.KModifier
import com.squareup.kotlinpoet.ParameterSpec
import com.squareup.kotlinpoet.PropertySpec
import com.squareup.kotlinpoet.TypeSpec
import com.squareup.kotlinpoet.ksp.toClassName
import com.squareup.kotlinpoet.ksp.toTypeName
import com.squareup.kotlinpoet.ksp.writeTo

class RobotGraphProcessorProvider : SymbolProcessorProvider {
    override fun create(environment: SymbolProcessorEnvironment): SymbolProcessor =
        RobotGraphProcessor(environment.codeGenerator, environment.logger)
}

/**
 * Writes `RobotGraph` in the package of the app's `RobotConfig` object, with one accessor for each
 * class that extends Gum's `Subsystem`, named after the class: `Drive` becomes `drive`. Each INIT
 * reads every accessor, so every subsystem exists from INIT.
 *
 * Each subsystem also gets a provider that makes one instance per run, passing the constructor
 * parameters that have no default from the graph; parameters with a default keep it. A subsystem
 * marked `@Inject` gets only the accessor, and Metro constructs it. Other bindings, such as a Pedro
 * `Follower`, come from `@ContributesTo(OpModeScope::class)` binding containers, which Metro merges
 * in.
 */
class RobotGraphProcessor(private val codeGenerator: CodeGenerator, private val logger: KSPLogger) :
    SymbolProcessor {
    private var written = false

    override fun process(resolver: Resolver): List<KSAnnotated> {
        if (written) return emptyList()
        val classes =
            resolver
                .getAllFiles()
                .flatMap { it.declarations }
                .filterIsInstance<KSClassDeclaration>()
                .toList()
        val configs = classes.filter { it.extends(ROBOT_CONFIG) }
        val config =
            configs.singleOrNull()
                ?: run {
                    logger.error(
                        "Gum: expected one RobotConfig object in TeamCode, found ${configs.map { it.qualifiedName?.asString() }}"
                    )
                    return emptyList()
                }
        // From every file, not getSymbolsWithAnnotation, which returns only changed files in an
        // incremental build.
        val subsystems =
            classes
                .filter {
                    it.classKind == ClassKind.CLASS &&
                        Modifier.ABSTRACT !in it.modifiers &&
                        it.extends(SUBSYSTEM.canonicalName)
                }
                .sortedBy { it.qualifiedName!!.asString() }
        val accessors = subsystems.groupBy {
            it.simpleName.asString().replaceFirstChar(Char::lowercaseChar)
        }
        for ((name, same) in accessors) {
            if (same.size > 1) {
                logger.error(
                    "Gum: subsystems ${same.map { it.qualifiedName!!.asString() }} would all be robot.$name; rename one",
                    same[1],
                )
                return emptyList()
            }
        }

        val scope = CodeBlock.of("%T::class", OPMODE_SCOPE)
        val graph =
            TypeSpec.interfaceBuilder("RobotGraph")
                .addKdoc(
                    "Every subsystem, once. Each INIT creates a new graph and passes it to programs as `robot`."
                )
                .addAnnotation(AnnotationSpec.builder(GRAPH_EXTENSION).addMember(scope).build())
                .addSuperinterface(ROBOT)
        for ((name, same) in accessors) {
            val subsystem = same.single()
            val type = subsystem.toClassName()
            graph.addProperty(PropertySpec.builder(name, type).build())
            if (subsystem.isInjected()) continue
            val params =
                subsystem.primaryConstructor?.parameters.orEmpty().filter { !it.hasDefault }
            graph.addFunction(
                FunSpec.builder("provide${name.replaceFirstChar(Char::uppercaseChar)}")
                    .addModifiers(KModifier.PRIVATE)
                    .addAnnotation(PROVIDES)
                    .addAnnotation(AnnotationSpec.builder(SINGLE_IN).addMember(scope).build())
                    .addParameters(
                        params.map {
                            ParameterSpec(it.name!!.asString(), it.type.resolve().toTypeName())
                        }
                    )
                    .returns(type)
                    .addStatement(
                        "return %T(%L)",
                        type,
                        params
                            .map {
                                CodeBlock.of("%N = %N", it.name!!.asString(), it.name!!.asString())
                            }
                            .joinToCode(),
                    )
                    .build()
            )
        }
        val files = (subsystems + config).mapNotNull { it.containingFile }
        FileSpec.builder(config.packageName.asString(), "RobotGraph")
            .addFileComment("Generated by Gum from TeamCode's subsystems. Do not edit.")
            .addType(graph.build())
            .build()
            .writeTo(codeGenerator, Dependencies(aggregating = true, *files.toTypedArray()))
        written = true
        return emptyList()
    }

    private fun List<CodeBlock>.joinToCode(): CodeBlock =
        CodeBlock.builder()
            .apply {
                forEachIndexed { index, block ->
                    if (index > 0) add(", ")
                    add(block)
                }
            }
            .build()

    private fun KSClassDeclaration.extends(name: String): Boolean =
        getAllSuperTypes().any { it.declaration.qualifiedName?.asString() == name }

    private fun KSClassDeclaration.isInjected(): Boolean = annotations.any {
        it.shortName.asString() == "Inject" &&
            it.annotationType.resolve().declaration.qualifiedName?.asString() ==
                INJECT.canonicalName
    }

    private companion object {
        const val ROBOT_CONFIG = "com.anshulnoori.gum.hardware.RobotConfig"
        val SUBSYSTEM = ClassName("com.anshulnoori.gum.core", "Subsystem")
        val ROBOT = ClassName("com.anshulnoori.gum.ftc", "Robot")
        val OPMODE_SCOPE = ClassName("com.anshulnoori.gum.ftc", "OpModeScope")
        val GRAPH_EXTENSION = ClassName("dev.zacsweers.metro", "GraphExtension")
        val PROVIDES = ClassName("dev.zacsweers.metro", "Provides")
        val SINGLE_IN = ClassName("dev.zacsweers.metro", "SingleIn")
        val INJECT = ClassName("dev.zacsweers.metro", "Inject")
    }
}
