---
table: SmartRules String channels()
properties:
  channel: BROKER, DIRECT
---

| Result                                                     |
|------------------------------------------------------------|
| = $properties.channel[0] + " or " + $properties.channel[1] |
