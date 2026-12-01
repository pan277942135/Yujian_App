# Delivery Mode Decision Matrix

| Classifier | Mask / contour | Selected route | Result |
|---|---|---|---|
| HIGH | Trusted / closed + valid PStar + bound FishPath | Full path | FULL_REVEAL |
| HIGH | Failed or untrusted | Real OrbOnly path ready | ORB_ONLY |
| LOW or MEDIUM | Any real state, including pending mask | None required | STATIC_RESULT immediately |
| HIGH | Trusted / closed, PStar Gate terminal unavailable | Full route cannot complete | STATIC_RESULT |
| HIGH | Untrusted, selected OrbOnly Gate expires | OrbOnly route cannot complete | STATIC_RESULT |
| READY | No selected route yet; gate remains pending | Reconcile by active Gate policy | Wait only within original deadline |
| FAILED | Any | No delivery | CLASSIFICATION_FAILED |
| Any | Cancelled or stale identity | No delivery | Reject stale event |

LOW/MEDIUM thresholds remain Top1 `<0.45` LOW; Top1 `>=0.45` with Top1-Top2 gap `<0.12` MEDIUM; otherwise HIGH. Static payloads do not invent masks, paths, glyph receipts or stage completions.
