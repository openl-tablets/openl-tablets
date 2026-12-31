# Types that never agree

`Value` reads itself. Its type changes on each compilation of the circle: an `Integer` gives a `String`, and a `String`
gives an `Integer`. The step then reads itself as an `Object`.
