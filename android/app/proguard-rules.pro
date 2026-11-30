# R8 rules for the release build, on top of the Android defaults.
#
# The app uses no reflection of its own: view binding and the AndroidX libraries carry
# their own consumer rules, and the engine modules are plain Kotlin. Add a rule here only
# for a class R8 removes or renames that is reached by name at run time.
