# ECDICT data attribution

The bundled QuickDict SQLite dictionary is a cleaned, ranked subset of the ECDICT
English–Chinese dictionary: https://github.com/skywind3000/ECDICT (MIT license,
see ECDICT-LICENSE.txt and the copy bundled in the Android assets).

Source: https://raw.githubusercontent.com/skywind3000/ECDICT/master/ecdict.csv
Source CSV SHA-256: `d1ecbdf9ee2b920afb6f430ca6b6bb9f559588cf0dff86e04bd255f9390843cc`

The builder keeps 40,000 entries ranked by the best positive BNC/FRQ rank, then
alphabetically, strips unused fields, normalizes the search key, and retains at
most three lines of the Chinese translation. It adds a small spelling index.
No ECDICT Python code or audio files are bundled.
