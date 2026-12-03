# Result Delivery Mode Report

The source maps FULL_REVEAL, ORB_ONLY and STATIC_RESULT to separate handoff modes. FULL_REVEAL requires trusted Mask/geometry and render prerequisites; ORB_ONLY carries no Mask SHA/version; STATIC_RESULT allows a non-animated Result path and does not hide the species name behind a Glyph animation.

RecognitionDeliveryModeIntegrationTest and deadline/reveal-policy tests cover the decision paths at JVM level. The STATIC_RESULT case now asserts the committed Result snapshot keeps the classifier species key and display name (test source aff952; exact-source CI pending). V1.4 runtime did not execute high-confidence, low-confidence, photo-only or deadline-expiry journeys. All three product delivery modes remain NOT_RUN on device.
