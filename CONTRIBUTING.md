# Contributing to this repository

## Translate ShareX

Anyone can contribute a translation. Edit the files in a GitHub fork and open a pull request. A partial translation is welcome. Both apps use English for missing entries.

### Android

Use the English XML files in [app/src/main/res/values](app/src/main/res/values) as the source. Put translations in a matching file under a locale directory such as `values-es`. For a new language, register its BCP 47 tag in [locales_config.xml](app/src/main/res/xml/locales_config.xml). Preview it under **Settings → Language** in ShareX. ShareX follows the device language by default. Android 13 and later also offer the same choice in Android Settings.

Keep resource names, XML markup, array order, and numbered placeholders such as `%1$s` and `%2$d`. Use plural categories appropriate for your language and always provide `other`. Run `./gradlew :app:processDebugResources` (`gradlew.bat` on Windows) and preview the screens in your target language.

### Web portal

Use [web/locales/en.json](web/locales/en.json) as the source. For a new language, add a JSON catalog named with its BCP 47 tag and register it with its writing direction in [i18n.js](web/lib/i18n.js). To preview it, select the language in Android and reopen the portal, including the connection and password screens. A standalone portal without an Android server uses browser language preferences.

Keep message keys and placeholders such as `{count}` and `{name}`. A plural entry must include `other` and can include any other plural categories the locale uses. Run `npm test` from `web/` to check the catalogs. Maintainers rebuild the Android portal archive when shipping web translation changes. See [web packaging](web/README.md#build-and-package).

### AI-assisted translations

Give the AI the English catalog and any existing target catalog. Ask it to fill missing entries for the target locale while preserving keys, placeholders, markup, and product names. For Android, ask for resource XML. For the portal, ask for JSON. Include the locale and affected screens in the pull request so a fluent speaker can review wording and layout before release.

## Getting started

Before you begin:
- This project is made using Android (Java). Make sure you have the latest version of Android Studio and Android SDK.
- Have you read the [code of conduct](CODE_OF_CONDUCT.md)?
- Make sure to check if an [issue exists](https://github.com/akanshSirohi/ShareX/issues) already & see if the issue is assigned to anyone or not.
- If no one is assigned you can start working on the issue.
- Make sure to leave a comment stating that you are working on the issue.

### Issue already assigned to someone? Ask before starting

If the issue is already assigned to someone, leave a comment asking how you can contribute. Please do not start working on your own without confirmation.

### Don't see your issue? Open one

If you spot something new, open an issue using a [template](https://github.com/akanshSirohi/ShareX/issues/new/choose). We'll use the issue to have a conversation about the problem you want to fix.

### Ready to make a change? Fork the repo

Fork using GitHub Desktop:

- [Getting started with GitHub Desktop](https://docs.github.com/en/desktop/installing-and-configuring-github-desktop/getting-started-with-github-desktop) will guide you through setting up Desktop.
- Once Desktop is set up, you can use it to [fork the repo](https://docs.github.com/en/desktop/contributing-and-collaborating-using-github-desktop/cloning-and-forking-repositories-from-github-desktop)!

Fork using the command line:

- [Fork the repo](https://docs.github.com/en/github/getting-started-with-github/fork-a-repo#fork-an-example-repository) so that you can make your changes without affecting the original project until you're ready to merge them.

Fork with [GitHub Codespaces](https://github.com/features/codespaces):

- [Fork, edit, and preview](https://docs.github.com/en/free-pro-team@latest/github/developing-online-with-codespaces/creating-a-codespace) using [GitHub Codespaces](https://github.com/features/codespaces) without having to install and run the project locally.

### Make your update:
Make your changes to the file(s) you'd like to update.

### Open a pull request
When you're done making changes and you'd like to propose them for review, open your PR (pull request). You can use the GitHub user interface for some small changes, like fixing a typo or updating a readme. You can also fork the repo and then clone it locally, to view changes and run your tests on your machine.

### Submit your PR & get it reviewed
- Once you submit your PR, others from the Docs community will review it with you. The first thing you're going to want to do is a [self review](#self-review).
- After that, we may have questions, check back on your PR to keep up with the conversation.
- We may ask for changes to be made before a PR can be merged. You can make any other changes in your fork, then commit them to your branch.

### Your PR is merged!
Congratulations! The whole community thanks you. :sparkles:

Once your PR is merged, you will be proudly listed as a contributor in the [contributor chart](https://github.com/Sangwan5688/BlackHole/graphs/contributors).

### Self review
You should always review your own PR first.

For content changes, make sure that you:
- [ ] Confirm the changes doesn't break anything else.
- [ ] Compare your pull request's source changes to staging to confirm that the output matches the source and that everything is rendering as expected. This helps spot issues like typos, content that doesn't follow the style guide, or content that isn't rendering due to versioning problems.
- [ ] Review the content for technical accuracy.
- [ ] Copy-edit the changes for grammar or spelling mistakes.
