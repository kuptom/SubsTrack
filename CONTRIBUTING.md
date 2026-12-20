# Contributing to SubsTrack

Thanks for your interest in contributing! This document explains how to get
started and what we expect from contributions.

## Ways to Contribute

- Report bugs and request features via [GitHub Issues](../../issues)
- Improve translations (Czech, English, German, Hungarian, Italian, Polish)
- Fix bugs or implement features
- Improve documentation and tests

## Development Setup

1. Fork the repository and clone your fork
2. Open the project in Android Studio (latest stable recommended)
3. Requirements: JDK 21, Android SDK (compileSdk 36)
4. Build: `./gradlew assembleDebug`
5. Test: `./gradlew test`

See [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) for a detailed setup guide.

## Pull Request Process

1. Fork the repository
2. Create a feature branch (`git checkout -b feature/amazing-feature`)
3. Make your changes
4. Ensure `./gradlew test` passes
5. Commit your changes (`git commit -m 'Add amazing feature'`)
6. Push to the branch (`git push origin feature/amazing-feature`)
7. Open a Pull Request

## Code Guidelines

- Follow the existing MVVM architecture — no business logic in composables
- UI: Jetpack Compose + Material 3, light/dark themes
- Localization: add strings to all `values-*` resource directories
- Room is the single source of truth; state flows through the ViewModel
- Include tests for new data-layer logic
- Keep diffs focused and small; one concern per pull request

## Reporting Bugs

Please include:

- Android version and device
- App version
- Steps to reproduce
- Expected vs. actual behavior

## License

By contributing, you agree that your contributions will be licensed under the
[MIT License](LICENSE).