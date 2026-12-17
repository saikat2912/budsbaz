# app — Flutter (Android first)

The Flutter project hasn't been generated yet; generate it on a machine with the Flutter SDK so the Android files match your installed version.

```bash
cd app
flutter create --org com.budsbaz --project-name budsbaz --platforms android .
flutter pub add flutter_riverpod dio drift flutter_secure_storage intl
flutter pub add --dev drift_dev build_runner
```

Then set `minSdk` to 28 (Android 9) in `android/app/build.gradle(.kts)` and enable localisation (`generate: true` in `pubspec.yaml`, `l10n.yaml` pointing at `lib/l10n/`).

## Planned structure

```
lib/
  main.dart
  core/          # dio client + token refresh, error mapping, theme, routing
  l10n/          # app_en.arb, app_hi.arb, app_kn.arb
  features/
    auth/        # S-01 language … S-06 location
    home/
    search/
    sell/
    chats/
    me/
```

One folder per feature, matching the backend modules. CI runs `flutter analyze` and `flutter test` as soon as `pubspec.yaml` exists.
