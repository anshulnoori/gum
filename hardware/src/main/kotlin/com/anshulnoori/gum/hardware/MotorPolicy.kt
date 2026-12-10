package com.anshulnoori.gum.hardware

/**
 * How Gum shapes the power code writes to one motor. Every motor gets the robot's default policy,
 * [RobotConfig.motorPolicy], unless its declaration names another:
 * ```kotlin
 * object RobotMap : RobotConfig("apex", motorPolicy = MotorPolicy(voltageCompensated = false)) {
 *     val intake by expansion.motor(2, GoBilda5202Series, policy = MotorPolicy(priority = 0))
 *     val shooter by expansion.motor(3, GoBilda5202Series, policy = MotorPolicy(budgeted = false))
 * }
 * ```
 *
 * Gum applies it at the end of every update, so a ramp keeps moving while code writes nothing.
 *
 * 1. [voltageCompensated] scales power by the nominal voltage over the battery voltage, so a power
 *    gives the same speed on a full battery as on a tired one, until it reaches full power.
 * 2. [rampSeconds] limits how fast power grows in magnitude: from 0 to full power in that time. A
 *    lower power and 0 apply at once, so stopping is never delayed.
 * 3. [budgeted] lets Gum scale the motor down while the robot's total current is over
 *    [RobotConfig.currentBudgetAmps]. Gum scales the lowest [priority] down first, and only scales
 *    the next priority once the lower ones are stopped; it restores the highest first. Leave a
 *    motor that must hold its speed, such as a flywheel, out of the budget.
 *
 * Libraries that find motors by name in the hardware map, such as Pedro, bypass the policy, but
 * their current still counts toward the budget.
 */
data class MotorPolicy(
    val voltageCompensated: Boolean = true,
    val rampSeconds: Double = 0.0,
    val budgeted: Boolean = true,
    val priority: Int = 0,
) {
    init {
        require(rampSeconds >= 0.0 && rampSeconds.isFinite()) {
            "A ramp of $rampSeconds s must be 0 or more"
        }
    }
}
