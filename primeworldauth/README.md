# PrimeWorldAuth

Plugin for PRIMEWORLD (Paper 1.16.5).

## Requirements
- Paper 1.16.5
- AuthMe
- PrimeWorldHub

## Behavior
- Uses AuthMe's own unauthenticated spawn. Set it to the temporary floating location in the hub using the AuthMe spawn command.
- Holds unauthenticated players in place and enables flight so they do not fall.
- Detects successful AuthMe login/registration through AuthMeApi.
- Runs the configured hub command (default: `hub`) after authentication, which uses the location saved by `/hub set` in PrimeWorldHub.

## Build
Run `mvn clean package`. Output: `target/PrimeWorldAuth.jar`.
