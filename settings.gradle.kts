rootProject.name = "ltr8-bytes"

// ltr8-unicode-units is not yet released, so it is built from its source: scripts/fetch-units.sh puts the commit
// UNITS_PIN names in .units/, and including that build resolves io.ltr8:ltr8-unicode-units to it. A .units/ at
// another commit would build against code the pin does not name, so it is refused as a missing one is.
val unitsPin = file("UNITS_PIN").readText().trim()
val unitsFetched = file(".units/PIN").takeIf { it.isFile }?.readText()?.trim()
if (unitsFetched != unitsPin) {
    throw GradleException(
        ".units/ is " + (unitsFetched?.let { "at $it" } ?: "missing") + ", and UNITS_PIN names $unitsPin: " +
            "run scripts/fetch-units.sh"
    )
}
includeBuild(".units")
