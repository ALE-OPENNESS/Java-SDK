# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).
The version numbers follow the O2G API version, as described in the
[Versioning](README.md#versioning) section of the README.

## [4.0.0] - 2026-12-26

First release targeting O2G 2.8. See also [From 3.x to 4.0.0](README.md#from-3x-to-400) in the README.

### Added

- `TelephonyService.putDeviceInService()` and `TelephonyService.putDeviceOutOfService()`. Requires O2G 2.8.
- `TelephonyService.makePilotOrRSIConsultationCall()` initiates a consultation call to a CCD pilot or an RSI point with an explicit transfer mode, given by the new `PilotTransferMode` enum: `FORCE_SUPERVISED`, `FORCE_NOT_SUPERVISED` or `NOT_FORCED` (the configuration of the pilot decides). Requires O2G 2.8.
- `TelephonyService.makePilotOrRSICall()` calls a CCD pilot or an RSI point, with an optional call profile.
- `TelephonyService.makeSupervisorCall()` calls the supervisor of a CCD agent.
- `TelephonyService.attachData()` accepts a `CallProfile`, to associate a call profile with an existing call. The correlator data may be `null` when only a call profile is attached.
- `TelephonyService.makeCall()` accepts a `secretIdentity` parameter, which asks the public network to hide the calling identity of an external call. It must be used together with `callingNumber`; the O2G server ignores it otherwise.
- `TelephonyService.unPark(deviceId)` retrieves the call parked on the device itself.
- `PartyInfo.Type.getTypeOfExternalNumber()` indicates whether an external number is national or international. Requires O2G 2.8.
- `PbxStatus.isCtiSecuredLink()`, `PbxStatus.getAfeConnectionStatus()` and `PbxStatus.getAfeRTIStatus()`.
- `OnAgentPOSRtiChangedEvent`, with the time spent by a CCD agent in each phone state.
- `OnLicenseExpirationEvent` and `OnServerStartEvent` maintenance events. O2G only sends `OnServerStart` to the applications that use a webhook.
- `CallCenterManagementService.getPilot()` accepts a `PilotTransferQueryParameters`.
- `UsersService.getLogins()` accepts an `onlyWithExtLogin` parameter.
- `CallCenterStatisticsService.createContext()`, `CallCenterStatisticsService.updateContext()` and `Context` accept a `PilotAbandonedCallsFilter`.
- `O2G.connect()` accepts a `TlsOptions`, to trust a private certification authority or, for development only, a self-signed certificate.
- `SessionMonitoringPolicy.onServerSwitched()` is called when the SDK switches to the other O2G server. It is a default method, so existing policies still compile.
- `IntrusionMode.STOP` and `Cause.NETWORK_NOT_OBTAINABLE`.

### Changed

- **Breaking:** the first parameter of `TelephonyService.unPark()` is now `unParkFrom`, the phone number of the device where the call is parked, instead of a call reference. Both are strings, so the compiler does not report an outdated call.
- **Breaking:** `CallCenterRealtimeEventListener.onPGAgenRtiChanged()` is renamed `onPGAgentRtiChanged()`. A class that extends `CallCenterRealtimeEventAdapter` without `@Override` still compiles with the old name, but no longer receives the event.
- **Breaking:** the connection is no longer retried when the O2G server refuses the login or the password. `openSession()` throws an `O2GCredentialsRejectedException`, and `getBehaviorOnConnectFailure()` is not called. During a recovery, `onSessionLost()` is called with the reason `CREDENTIALS_REJECTED`.
- **Breaking:** the deprecated `TelephonyService.makeCall()` methods with a `String associatedData` now convert the text to hexadecimal, as expected by the O2G server. Applications that already convert it must stop doing so.
- **Breaking** for the classes that implement `TelephonyService`, `UsersService` or `CallCenterManagementService` themselves, for example in tests: these interfaces have new methods.

### Deprecated

- `getKey()` on the five call center real-time events (agent, pilot, queue and both types of processing groups). Use `getNumber()`.

### Fixed

- After a recovery, the `Session` object and the services already retrieved by the application remain valid, including after a switch to the secondary server. Closing a session during its recovery now stops the recovery.
- The event channel is reopened when the O2G server closes it. The SDK used to loop endlessly without receiving events.
- A statistics file request in progress when the session is lost now completes with an error, instead of never completing.
- `TelephonyService.makeCall()` sends the `CorrelatorData` as a hexadecimal string.
- `TelephonyService.unPark()` sent a `heldCallRef` field that is not part of the O2G API. It now sends `unParkFrom`, or no body when the call is parked on the same device.
- `TelephonyService.toggleInterphony()` uses the `PUT` method instead of `POST`.
- `TelephonyService.retrieve()` sends `loginName`.
- `CallCenterAgentService.cancelSupervisorHelpRequest()` and `CallCenterAgentService.rejectAgentHelpRequest()` cancel the help request, instead of an intrusion.
- `CallCenterManagementService.getPilot()` returns `null` when the pilot does not exist, as documented, instead of throwing an exception.
- The real-time filters on processing groups are sent as `pgAgentFilter` and `pgOtherFilter`, as documented by O2G.
- `AnalyticsService.getChargings()` sends the list of charging files.
- `Incident.getEquipement()` returns the equipment sent by the server. It was always empty.
- `UsersService.getLogins()` and `UserManagementService.getLogins()` separate the node ids with a comma, as documented by O2G, instead of a semicolon. Only requests with several nodes are affected.
- `MessagingService.deleteVoiceMessages()` separates the message ids with a comma, as documented by O2G, instead of a semicolon. Only requests with several messages are affected.
- Documentation: 21 Javadoc examples that did not compile, and the generation of the Javadoc with recent Java versions.

### Security

- Security and robustness improvements. Upgrading is recommended for all users.

## Earlier versions

The changes made before 4.0.0 are not listed here. See the
[commit history](https://github.com/ALE-OPENNESS/Java-SDK/commits/main).
