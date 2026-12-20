# Store listings

English (US) drafts for the next release. Both store names stay the same.
The release workflow uploads release notes separately.

## Google Play

### App name

```
Moving Eyes Painting
```

### Short description

```
Hide your phone behind a Halloween portrait and watch the eyes blink.
```

### Full description

```
Cut the eyes out of a printed portrait and put your phone or tablet behind it. The portrait blinks and looks around the room.

Drag each eye into place and resize it to fit the hole. Tap Play to hide the controls. Save the layout for next Halloween.

Three eye styles are free. A one-time purchase adds nine more, including cat eyes and bloodshot eyes. It also lets you adjust how often the eyes blink and make them react when you clap.
```

## App Store

### Name

```
Moving Eyes for Paintings
```

### Subtitle

```
Make a portrait blink
```

### Promotional text

```
Hang a family portrait by the front door this Halloween. See how long it takes someone to notice it looking around.
```

### Keywords

```
halloween,decoration,spooky,haunted,prop,creepy,party,scare,animatronic,jackolantern
```

### Description

```
For Halloween, print a family photo and cut out the eyes. Put your iPhone or iPad behind the photo and watch the face blink.

Drag the eyes to match the holes and adjust their size. Tap Play to hide the controls. Save the layout to use it again next year.

Three eye styles are free. A one-time purchase unlocks the rest, from cat eyes to bloodshot eyes. It also lets you change how the eyes move and make them react to sounds, like a knock at the door.
```

## Review notes (App Store)

This app is exposed to a **4.3 minimum functionality** rejection. A reviewer
opens it, sees a black screen with two eyes, and has no way to know what it is
for. The fix is to show them.

Already in the App Review Notes field:

```
This app is a physical Halloween decoration rather than a screensaver. You cut
two eye holes in a painting or a sheet of cardboard and tape the device behind
it, so the eyes appear to belong to a face watching the room.

That is why most of the app is an alignment tool. The canvas renders at the
device's true physical size, distances are shown in millimetres, and the
snapping and measuring exist so the eyes line up with holes cut by hand.

The paid unlock is a single non-consumable that adds extra eye styles, the
motion controls, and microphone reactivity. Microphone audio is analysed on
device for loudness and direction only. It is never recorded, stored, or
transmitted, and everything else in the app works if the permission is denied.
```

The live version also names the attached video and the IAP by id, and closes
with "There is no account and no sign-in anywhere in the app." Sign-in required
is unchecked, which is true and saves a round trip.

`IMG_0050.mov` is attached to the review, which is better than a link: it can't
rot, and a reviewer who never leaves App Store Connect still sees it. That video
was the highest-risk gap in this document and it is now closed.

## Data safety and privacy labels

Both must match `pages/privacy.html`, published at
https://elijah-dangerfield.github.io/MovingEyes/privacy.html

The first draft of this section was wrong, and so was the privacy policy it was
written against. Both said crash logs and nothing else. The app also ships app
events and Warn+ logs to Grafana Cloud, with an `install_id` and a `session_id`
on every record (`GrafanaLogTree.kt`), and the policy went as far as claiming no
analytics SDKs at all. A Data safety form that contradicts the linked policy is
its own policy violation, so the policy was rewritten first and both labels
follow it.

### Google Play Data Safety, filed

| Question | Answer |
|---|---|
| Collects or shares user data? | Yes |
| Data types | App interactions; Crash logs; Diagnostics; Device or other IDs |
| Purpose, all four | Analytics |
| Shared with third parties? | No |
| Optional? | No, required. There is no analytics opt-out in Settings |
| Processed ephemerally? | No. It is stored by Sentry and Grafana |
| Encrypted in transit? | Yes |
| Deletion requests? | Yes, https://elijah-dangerfield.github.io/MovingEyes/privacy.html#delete-data |
| Microphone / audio | **Not collected.** Processed on device and discarded. Play's guidance is that on-device-only processing is not collection. |

`install_id` is a random per-install UUID, not the advertising ID, but Play's
"Device or other IDs" covers app-generated identifiers that persist across
sessions, so it is declared. Over-declaring costs nothing; under-declaring is
the violation.

### Apple privacy labels, filed

The form lists Device ID, Product Interaction, Crash Data and Performance Data
for analytics. It marks all four as unlinked to the user and unused for tracking. Everything else is Data Not Collected, audio included. The
product page preview reads "Data Not Linked to You".

## Original console setup, September 2026

**Play: App content is fully declared.** As of 2026-09-07 the dashboard shows no
outstanding setup tasks. Privacy policy URL, Sign in details, Ads, Government
apps, Financial features, Health apps, Advertising ID and Data safety were filed
in this pass; Elijah did Content ratings and Target audience alongside, and the
store listing with its graphics is saved.

One answer worth remembering, because it is a judgment call rather than a fact:
**Sign in details is "No"**. Google's Yes branch lists "payments... or access
tiers", which the Pro unlock is, but choosing Yes forces a checkbox attesting
that the details you supply "provide full access to all the features and
content, including premium or paid content". With no credentials and no bypass
build, that attestation would be false. The declaration is fundamentally about
login credentials, there are none, and Play's reviewers test in-app products
through their own test-purchase flow. If you would rather take the strict
reading, add the review account as a licence tester first and then switch it.

**App Store Connect.** The blank New App page was exactly what it looked like:
no registered App ID, so the bundle-ID dropdown had nothing to offer and the
form never rendered. Registering the identifier fixed it in one step.

- App ID `com.dangerfield.movingeyes.MovingEyes`, description "Moving Eyes", no
  extra capabilities. Note this is the *iOS* bundle ID, from
  `apps/ios/Configuration/Config.xcconfig`; Android's applicationId is
  `com.dangerfield.movingeyes`, one component shorter. Inherited from the
  template and harmless, since the two stores never compare them.
- App record: Apple ID `6809042247`, SKU `movingeyes-ios-001`, iOS only,
  English (U.S.).
- Saved: name, subtitle, promotional text, description, keywords, support and
  marketing URLs (both the Pages site), version 1.0, copyright
  "2026 Nightjar Labs LLC", category Entertainment, content rights declared as
  no third-party content, review notes, review contact, and 7 screenshots.
- **Age rating 4+**, in 172 countries. Every question answered None or No,
  including horror and fear themes: the app renders animated eyes on black with
  no gore and no jump scares. "Infrequent/Mild" would have been the cautious
  read and would have cost a 9+ rating for nothing.
- **Pricing: free, all 175 territories.** The app is free; the Pro unlock is the
  in-app product.

## The in-app purchase

One non-consumable, in both stores, and the id has to match the code exactly or
the store returns no product and the paywall has nothing to sell.

```
Product ID    movingeyespro
Display name  Moving Eyes Pro
Description   Unlock every feature including sound reactivity!
Price         $0.99
Type          Non-consumable, all countries
```

`MovingEyesProduct.UnlockEverything` in
[BillingModels.kt](../libraries/billing/src/commonMain/kotlin/com/dangerfield/movingeyes/libraries/billing/BillingModels.kt)
was `moving_eyes_unlock_everything` and is now `movingeyespro`. That mismatch
would have shipped as a paywall with no price and a dead buy button, and it
would not have shown up until a real device hit a real store.

App Store Connect listed `movingeyespro` as approved on December 20, 2026.
