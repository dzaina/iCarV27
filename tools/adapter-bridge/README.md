# Landmark AdapterApi bridge (no Magisk)

`com.landmark.adapter.service/.AdapterApiService` is **exported**, no bind permission.

1. `bindService(pkg=com.landmark.adapter.service, cls=…AdapterApiService)`
2. AIDL `IAdapterApi.getManager("vehicle_service")` → `IVehicle`
3. `IVehicle.getFunctionValue(functionId)` → Parcelable `FunctionValue{functionId,areaId,status,value}`

Key IDs (from `dumpsys activity service …AdapterApiService`):

| ID | Name | Use |
|----|------|-----|
| 0xA10E | FUNCTION_SOC | HV battery % |
| 0xA044 | FUNCTION_DYNA_ENDURANCE | dynamic EV range km |
| 0xA045 | FUNCTION_STANDARD_ENDURANCE | standard EV range km |
| 0xA339/A340/A341 | DRVRANGE WLTC EV/OIL/SUM | cycle ranges |
| 0xA0D7 | FUNCTION_N_DISPLAY_GEAR | P/R/N/D (1..4) |
| 0xA1C1 | FUNCTION_DISP_TOTDST | odometer km |
| 0xA08F–A096 | TPMS P/T | pressure / temp |

App client: `LandmarkAdapterBridge.kt` (v1.2.7+).
