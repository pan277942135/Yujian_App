# Delivery Mode Test Report

| Scenario | Test evidence | Result |
|---|---|---|
| HIGH + trusted closed mask + PStar + FishPath | Full-flow integration | FULL_REVEAL snapshot/handoff passes |
| HIGH + untrusted mask + valid OrbOnly return path | D05 | ORB_ONLY snapshot validates and attaches to shared Result route |
| LOW + trusted closed mask + no path | D01 | STATIC_RESULT retains true trusted mask/closed contour and attaches without visual receipts |
| LOW + mask pending | D02 | STATIC_RESULT commits without waiting for SlimSAM; real PROCESSING/PENDING states retained |
| MEDIUM + trusted mask | Delivery integration | Same STATIC_RESULT contract |
| Trusted mask + PStar expiry | D03 | Automatic static fallback |
| Selected OrbOnly path expiry | D04 | Automatic static fallback |
| Classifier failure | Delivery integration | Remains non-navigable; no static conversion |

Each snapshot passes the same session/attempt/photo/model/classifier identity rules and enters the shared Store Result navigation route. These tests do not exercise visual UI, device edit/save interactions or physical navigation.
