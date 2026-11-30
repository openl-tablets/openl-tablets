# Table moved in one branch, changed in the other

The phase writes its own `Rates.xlsx`: the one of the other phases, with the Datatype `Side` at `D1:E6`, beside
`rate` and past its last row.

The side branch inserts FR and IT into `rate`. The empty rows under `rate` are too few for both, and `Side` keeps
the rows under `rate` from moving down, so OpenL Studio moves the table below `minAge`. Master changes the rate of US
where the table was. Sync finds the table at its new place by its header and merges the change of master there.
