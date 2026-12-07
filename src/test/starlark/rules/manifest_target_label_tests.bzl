"""Tests that the KotlinBuilder is told the Target-Label spelling the jar fold writes."""

load("@rules_testing//lib:analysis_test.bzl", "analysis_test")
load("//kotlin:jvm.bzl", "kt_jvm_library")
load("//src/test/starlark:case.bzl", "suite")
load(":util.bzl", "values_for_flag_of")

def _manifest_target_label_is_the_folded_spelling(env, target):
    compile = env.expect.that_target(target).action_named("KotlinCompile")

    # The fold stamps str(ctx.label); the builder stamps its own jars the same way.
    values_for_flag_of(compile, "--manifest_target_label").contains_exactly([str(target.label)])

def _test_manifest_target_label_is_the_folded_spelling(test):
    lib = test.got(
        kt_jvm_library,
        name = "lib",
        srcs = [test.artifact(name = "Lib.kt")],
    )
    analysis_test(
        name = test.name,
        impl = _manifest_target_label_is_the_folded_spelling,
        target = lib,
    )

def manifest_target_label_tests(name):
    suite(
        name,
        manifest_target_label_is_the_folded_spelling = _test_manifest_target_label_is_the_folded_spelling,
    )
