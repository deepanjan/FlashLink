# Security

## What the app does

- Every message is encrypted on the sending phone with AES-256-GCM, using a
  key that the two phones derive from their pairing code. The relay and the
  local network only ever see bytes they cannot read.
- Everything the app keeps on the phone - the device key, the keys of the
  friends, the chat history, the photos and the voice notes - is encrypted
  with a key that lives in the Android Keystore. On a phone with a secure
  element the key never leaves the chip.
- The app asks for no account, no contacts, no location and no cloud
  storage. It has no analytics and no advertising.
- The app does not back its data up to the cloud, so a copy of the phone's
  files is the only thing that could be stolen, and it is worth nothing.

## The relay

The relay that carries messages between different networks is not part of
this repository. Its address is not in the source and is not shown in the
app, and it is opened by a key that only the author's build carries.

- A client without the key cannot register a new inbox, so the relay cannot
  be used by strangers.
- A phone that was already known before the key existed may keep using the
  relay with its own token, so old installations are not cut off.
- The relay keeps no message history and cannot read a message.
- The relay limits how many routes one connection may send and how many
  clients may be connected at once.

The key can be changed at any time. When it is changed, only builds made
afterwards can reach the relay.

## Reporting a problem

If you find a weakness in FlashLink, please report it privately to the
author instead of opening a public issue. Include what you did, what you
expected, and the version of the app you used.

Please do not test against the relay of somebody else, and do not try to
reach it with a key you did not receive from its owner.
