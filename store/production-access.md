# Production access application: draft answers

Google's wording changes now and then, so match these to the questions on the
form. Items in [brackets] are facts only you know. Edit anything that does not
match what happened.

## About the closed test

How did you recruit testers?
Personal contacts on a first closed track, plus a tester-exchange community
(AppHive) on a second track. [Confirm, and add the number of testers.]

How easy was it to recruit testers?
[Your answer.]

How engaged were testers, and did they use the features a real user would?
Testers installed the app as their phone app and used calling, call history
and contacts. [Add what you saw: how many stayed opted in, how often they
used it.]

Summarise the feedback and how you collected it.
Collected directly from testers by message. Reports covered in-call proximity
and audio routing, a crash on the Settings screen, contact-form validation,
the empty state in search, and support for older Android versions. [Remove
or add items to match what testers actually sent.]

## About the app

Who is the intended audience?
Android users who want a simple, large-type, flat "Metro" style phone app,
including people who miss that design and users of keypad or flip phones.

What value does it give users?
A complete default phone app (dialer, in-call screen, history, contacts,
blocking) with no ads, no account and no data collection.

Expected installs in the first year?
[Your estimate, for example 1,000 to 10,000.]

## About readiness

What changes did you make because of the closed test?
Fixed in-call proximity and audio-route handling, fixed a Settings crash,
tightened contact-form validation, added a "no results" state to search, and
lowered the minimum Android version to Android 10. Also added contact groups,
a redesigned incoming-call screen, statistics, and large-text fixes.

How did you decide the app is ready for production?
It ran through two closed tracks over several releases, the reported problems
are fixed, and each release passes unit tests, lint and a minified-build
check before upload.
