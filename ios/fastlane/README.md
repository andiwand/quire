fastlane documentation
----

# Installation

Make sure you have the latest version of the Xcode command line tools installed:

```sh
xcode-select --install
```

For _fastlane_ installation instructions, see [Installing _fastlane_](https://docs.fastlane.tools/#installing-fastlane)

# Available Actions

## iOS

### ios build

```sh
[bundle exec] fastlane ios build
```

Build the signed .ipa for the App Store (version:, build_number:)

### ios upload_build

```sh
[bundle exec] fastlane ios upload_build
```

Upload the .ipa of the lane build to TestFlight

### ios screenshots

```sh
[bundle exec] fastlane ios screenshots
```

Take the App Store screenshots of the iPhone and the iPad, and frame them

### ios upload_listing

```sh
[bundle exec] fastlane ios upload_listing
```

Upload the framed screenshots to App Store Connect (ASC_KEY_ID, ASC_ISSUER_ID, ASC_KEY_CONTENT)

### ios listing

```sh
[bundle exec] fastlane ios listing
```

Upload the texts of metadata/ to App Store Connect (version:)

----

This README.md is auto-generated and will be re-generated every time [_fastlane_](https://fastlane.tools) is run.

More information about _fastlane_ can be found on [fastlane.tools](https://fastlane.tools).

The documentation of _fastlane_ can be found on [docs.fastlane.tools](https://docs.fastlane.tools).
