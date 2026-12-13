# Peugeot 405 ECU compatibility matrix (SILVER DRIVE)

This document separates what the app currently implements from vehicle/ECU fitment claims that still require physical verification.

## Current app capability

| Area | Current status | Notes |
|---|---|---|
| Adapter transport | Implemented, not vehicle-tested | Bluetooth Classic SPP ELM327-compatible adapter. BLE-only adapters are not supported by this transport implementation. |
| ECU family selection | Implemented | User can select a candidate profile manually. |
| ECU family auto-identification | Limited | Uses explicit text reported/entered from the ECU label; it does not identify an ECU from the car model or ELM protocol number. |
| Live standard OBD-II data | Implemented, availability-dependent | Reads supported Mode 01 PIDs only, such as RPM, speed, coolant temperature, load, intake data, voltage and runtime. |
| Stored / pending / permanent emissions DTCs | Implemented, availability-dependent | Standard OBD-II Modes 03, 07 and 0A. These are not a complete manufacturer-specific system scan. |
| Freeze frame | Implemented, availability-dependent | Limited standard Mode 02 snapshot. Unsupported values are omitted. |
| Crouse/Siemens proprietary diagnostics | Not implemented | No proprietary commands, CNG controller commands, coding, adaptation, actuator tests, ECU writing or flashing are enabled. |
| Real vehicle compatibility | Not verified | Requires the exact vehicle, ECU label/part numbers and a compatible physical adapter for testing. |

## ECU candidate matrix

| Candidate shown in app | Evidence / intended use | Confidence and remaining checks |
|---|---|---|
| Siemens SIM2K-48VR | Candidate for Peugeot 405 / Pars applications, including some bi-fuel variants. | Candidate only. Confirm the complete hardware number, software/calibration number, connector and vehicle year. Do not infer support from the model name alone. |
| Crouse CCX / Siemens, 3 connectors | Commercial fitment listings identify a Crouse-branded Siemens CCX unit for Peugeot 405 XU7 bi-fuel and describe three connectors. | Fitment evidence only, not a diagnostic protocol specification. Confirm the label and part number physically. |
| Crouse CCX ECMB | Kept as a separate catalogue candidate. | Must not be conflated with the three-connector CCX candidate. Exact fitment and diagnostic protocol remain unverified. |
| Siemens SIM2K-IB | Kept as a separate candidate because some bi-fuel layouts may use a distinct gas ECU/module. | Confirm whether the vehicle has a single integrated bi-fuel ECU or separate petrol/gas modules, then identify each module independently. |
| CIX48 / CBR | Retained as catalogue candidates from prior project research. | Exact Peugeot 405 fitment, hardware numbers and diagnostic protocols remain unverified. |

## What the app may safely claim today

1. The user can choose SIM2K-48VR or the Crouse CCX three-connector candidate in the ECU profile picker.
2. The profile picker is an identification aid; selecting a profile does not prove that the connected ECU is that family.
3. If the adapter and ECU respond to standard OBD-II, the app can read only the supported standard services/PIDs implemented in the app.
4. A successful ELM protocol negotiation is a transport result, not proof of ECU identity or CNG-system diagnostic coverage.
5. A no-response result does not prove that the ECU is defective. The vehicle may require a different adapter, wiring/interface, protocol or manufacturer diagnostic tool.

## Vehicle verification checklist

Before marking a particular ECU variant as tested, record:

- Vehicle: Peugeot model, engine code, model year and petrol/bi-fuel configuration.
- ECU label: manufacturer, full model string, hardware/part number and software/calibration number.
- Physical connector: number of connectors, connector keying and visible pin labels. Never infer pin assignments from connector count alone.
- Adapter: exact make/model/chipset, Bluetooth Classic SPP or BLE, and supported electrical/protocol interfaces.
- Connection result: adapter identity, negotiated OBD protocol, supported PID bitmap and timestamp.
- Read-only scan result: supported Mode 01 PIDs and DTC responses for Modes 03/07/0A, including an explicit indication when a service is unsupported or returns no data.

Do not probe unknown pins, short vehicle connector pins, send guessed initialization sequences, or issue write/actuator commands. Use a wiring diagram and a qualified automotive technician for electrical verification.

## Definition of verified support

A row can be upgraded from **candidate** to **vehicle-tested** only after a repeatable read-only connection test on the exact ECU hardware/software variant, with the test vehicle and adapter details recorded. A vendor-specific protocol must remain marked unsupported until its protocol documentation or a validated diagnostic trace is available.
