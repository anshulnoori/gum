# Hardware configuration from code

A robot's wiring is declared once, in Kotlin, in the FTC app module.
The build generates the FTC robot configuration from it, the Robot Controller activates that configuration at app start when its wiring is new, and code resolves devices through the same declarations.

## Declare the wiring

Put one `RobotConfig` object in its own Kotlin file in TeamCode, and name that file in TeamCode's `build.gradle`: `gum { robotMap = file('src/main/java/org/firstinspires/ftc/teamcode/config/RobotMap.kt') }`. The file may use only Gum's hardware types, not the FTC SDK, because the build also compiles it alone:

```kotlin
object RobotMap : RobotConfig("apex") {
    private val control = controlHub()
    private val expansion = expansionHub(address = 2)

    val frontLeft by control.motor(0, GoBilda5202Series)
    val claw by control.servo(0)
    val imu by control.i2c(0, ControlHubImuBhi260ap)
    val pinpoint by control.i2c(1, GoBildaPinpoint)
    val liftLeft by expansion.motor(0, GoBilda5202Series)
    val limelight by limelight()
    val camera by webcam("A1B2C3D4")
}
```

Each property name is the device's configuration name.
The configuration name must use lowercase letters, digits, and underscores, because it is also an Android resource name.
Declaring a port the hub lacks, a port twice, or a name twice fails the build with a message naming the problem.
Expansion Hubs must connect to the Control Hub over RS485; hubs connected only over USB need serial numbers and are not supported.
`servoHub(address)` declares a REV Servo Hub on the RS485 bus, with `servo` and `crServo` on ports 0 to 5. Every hub needs its own address.
Several I2C devices can share a bus, but not two at the same fixed I2C address, such as two REV color sensors (0x52); that fails the build and names both, so put one on another bus.

USB devices belong to the robot, not to a hub:

1. `limelight(usbId = 0)` declares a Limelight 3A. Its address is 172.29.<usbId>.1, where `usbId` is the USB ID on the Limelight's settings page; leave it at 0 unless that was changed. Limelight supports one per Control Hub, so a second is a build error.
2. `webcam(serialNumber)` declares a USB webcam. The SDK finds a webcam by its serial number, so copy it from the webcam's entry in Configure Robot on the Driver Station after a scan. Two webcams with one serial number are a build error.

These sources are compiled for the build machine as well as the robot, so they can use Gum's `hardware` module and the Kotlin standard library, but not the FTC SDK.

## Use the devices

`hardware` resolves a declared device to its SDK type: `hardware(RobotMap.frontLeft)` is a `DcMotorEx`, `hardware(RobotMap.pinpoint)` is a `GoBildaPinpointDriver`, `hardware(RobotMap.limelight)` is a `Limelight3A`, and `hardware(RobotMap.camera)` is a `WebcamName`.
It works on the OpMode thread while an OpMode runs. A subsystem resolves only the devices it owns, in its constructor defaults.
A mistyped device is a compile error.

Programs built with the generated `teleop`, `autonomous`, and `utility` check the configuration at every INIT: if the active configuration lacks a declared device, INIT fails with one message listing every missing device.
The robot configuration comes from the installed app, so a Sloth deploy cannot change it. When `RobotMap` has changed since the app was installed, such as a device moved to another port, INIT fails and asks for the app to be installed again, instead of running the old wiring.

## Write caching

Each write to a motor or servo is a command on the hub's serial bus, so a loop that writes nearly the same value every update spends bus time for no change.
A motor, servo, or CR servo can opt in with a cache tolerance:

```kotlin
val lift by expansion.motor(0, GoBilda5202Series, cacheTolerance = 0.01)
val claw by control.servo(0, cacheTolerance = 0.005)
```

`hardware(RobotMap.lift)` then returns a wrapper of the SDK device that skips a power, or a servo position, within the tolerance of the last value it sent.
The comparison is with the last value sent, not the last one asked for, so a slow ramp still moves the mechanism once it has moved more than the tolerance.
It always sends exact 0 and a change of sign, so a mechanism always stops and reverses.
Changing the direction, run mode, velocity, motor enable, servo range, or PWM settings through the wrapper makes the next write go through.
The wrapper lasts for the session, and servo wrappers keep the SDK's `PwmControl`.
When a hub stops responding and comes back, such as after a power loss, Gum forgets every cached value so the next writes go through.

The default tolerance is 0: Gum returns the SDK device itself, which already skips a write equal to the last one sent less than 500 ms ago.
Only writes through `hardware(...)` are cached; a library that finds the device by name in `hardware.map`, such as Pedro, writes to the SDK device directly.
Motor velocity and target position are not cached.
A tolerance below 0 or not a number fails the build.

## Motor power

Every motor from `hardware(...)` is a `Motor`, shaped by a `MotorPolicy`. The robot's default policy compensates for battery voltage and counts toward the current budget at priority 0. RobotMap can change the default and the budget for the whole robot, and any motor can name its own policy, or `policy = null` to send powers exactly as written:

```kotlin
object RobotMap : RobotConfig("apex", motorPolicy = MotorPolicy(), currentBudgetAmps = 16.0) {
    val intake by expansion.motor(2, GoBilda5202Series, policy = MotorPolicy(priority = 0))
    val transfer by expansion.motor(0, GoBilda5202Series, policy = MotorPolicy(priority = 1))
    val shooter by expansion.motor(3, GoBilda5202Series, policy = MotorPolicy(budgeted = false))
}
```

Gum sends each motor's shaped power at the end of every update:

1. Voltage compensation multiplies power by `Power.nominalVolts` (12 V) over the battery voltage, so a power gives the same speed on a tired battery, until it reaches full power.
2. A ramp grows power by at most full power per `rampSeconds`. Less power, 0, and the start of a reversal are sent at once, so stopping never waits.
3. The current budget: Gum reads each hub's total input current, so every motor, servo, and sensor counts, including motors a library such as Pedro writes directly. While the total is over the budget, the lowest priority still running slows, faster the further over; a higher priority only slows once every lower one has stopped. Under the budget, the highest priority comes back first, at half of full power per second. A motor out of the budget, such as a flywheel, is never slowed.
4. Speed control: with `velocityGains` set, `motor.velocity = ticksPerSecond` holds that speed with `kS * sign(target) + kV * target + kP * (target - measured)`, compensated for voltage, reading the encoder from the update's bulk read. The motor's encoder cable must be plugged in. Without gains, `velocity` uses the hub's own speed control.

`tuneVelocity(RobotMap.shooter)`, as a program's whole setup, finds kS and kV by itself and then holds a speed so kP can be tuned from the gamepad; see its KDoc.

`Power.nominalVolts` and `Power.budgetAmps` can be changed live in Panels; a budget set there replaces RobotMap's until the app restarts. Gains on a `@Configurable` object can be tuned the same way. A telemetry line, "Gum power", shows the battery voltage, the total current, the budget, and each priority's scale, and Gum's telemetry log records it with the rest.

The battery and the hub currents are read on background threads every 50 ms, because each read is its own hub transaction. Libraries that write motors they find by name in `hardware.map`, such as Pedro, bypass the policy.

## Build

Apply `com.anshulnoori.gum.hardware` to the FTC app module after `com.android.application`. It:

1. Compiles the `robotMap` file alone, once per project, on the build machine, with the `kotlin-compiler-embeddable` of the app's Kotlin version.
2. For each variant, runs Gum's generator, which writes `res/xml/<name>.xml`, a Java class with an `@OnCreate` hook, and `GumPrograms.kt`: `teleop`, `autonomous`, and `utility` in the config object's package, typed to the `RobotGraph` there.
3. Leaves the file in the app's own sources, so the robot uses the same declarations.

The generator writes the format the FTC SDK 12.0 writes: a `LynxUsbDevice` with serial number `(embedded)` and parent module address 173, one `LynxModule` per Control or Expansion Hub and one `ServoHub` per Servo Hub, and device tags from the SDK's device annotations.
USB devices follow the `LynxUsbDevice`, directly under `<Robot>`: a `Webcam` with its serial number, and an `EthernetDevice` with the Limelight's `ipAddress`, which the SDK passes to `Limelight3A`. The SDK names a scanned Limelight after the hub's own address on that link; Gum uses the Limelight's address, because the SDK only uses that serial number to name the device.

## Activation

The SDK lists every `res/xml` resource whose root is `<Robot type="FirstInspires-FTC">` as a read-only configuration.
The Robot Controller activity calls `@OnCreate` hooks at the end of `onCreate`, before its service connects and it builds the hardware map from the active configuration.
The generated hook runs then and decides whether to make the generated configuration active:

1. New wiring: the build stores a SHA-256 hash of the generated XML in the hook, and the Robot Controller keeps the hash of the last wiring it started with. When the hash differs, as on the first install or after the Kotlin wiring changes, the hook activates the generated configuration and logs the one it replaced.
2. Unchanged wiring: the hook keeps whatever the Driver Station chose and logs that it kept it. A configuration chosen in Configure Robot stays active through app restarts and reinstalls of the same wiring.
3. Renumbered resource: the SDK saves the active configuration as its name and resource ID, and loads the resource by ID. A rebuild can renumber resources, so when the generated configuration is active under an old ID, the hook activates it again with the new one.

When another configuration is active and lacks a declared device, INIT fails and names the configuration to select.
A read-only configuration cannot be edited on the robot; change the Kotlin and reinstall.

Status: generation, packaging, and the hook's presence in the APK are verified. The Limelight and webcam serial numbers parse to the SDK's serial number types on the JVM, and `Limelight3A` accepts them. On a Control Hub (Android 7.1.2), an earlier hook that activated at every app start replaced the configuration the team had selected at install. Keeping a Driver Station choice across restarts, and a Limelight or webcam from this configuration, have not yet run on a Control Hub.
