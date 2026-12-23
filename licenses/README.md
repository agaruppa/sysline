# Bundled fonts and licenses

All fonts shipped in `res/font/` are licensed under the
**SIL Open Font License, Version 1.1** (OFL-1.1). The full license text for each
family is in this directory; the copyright line at the top of each file names
the project that owns the font.

| Font | File in `res/font/` | Font file (upstream) | Version | License |
|---|---|---|---|---|
| Inter (default since 4.1) | `inter.xml` → `inter_vf.ttf` | `InterVariable.ttf` (rsms/inter) | 4.001 | `OFL-Inter.txt` |
| Nunito | `nunito.xml`, `nunito_light.xml` → `nunito_vf.ttf` | `Nunito-VF.ttf` (googlefonts/nunito) | VF | `OFL-Nunito.txt` |
| Jost | `jost.xml` → `jost_vf.ttf` | `Jost[wght].ttf` (indestructible-type/Jost) | 3.710 | `OFL-Jost.txt` |
| Poppins | `poppins.xml` → `poppins_regular.ttf` | `Poppins-Regular.ttf` (itfoundry/Poppins) | 4.004 | `OFL-Poppins.txt` |
| Literata | `literata.xml` → `literata_vf.ttf` | `Literata[opsz,wght].ttf` (googlefonts/literata) | 3.103 | `OFL-Literata.txt` |
| Atkinson Hyperlegible | `atkinson.xml` → `atkinson_regular.ttf` | `AtkinsonHyperlegible-Regular.ttf` (Braille Institute) | 1.006 | `OFL-AtkinsonHyperlegible.txt` |

License texts were taken from the upstream `google/fonts` repository
(`ofl/<family>/OFL.txt`) on 2026-12-23. The license embedded in each TTF
(`name` table, ID 13/14) states the same: "This Font Software is licensed under
the SIL Open Font License, Version 1.1."

The fonts are bundled unmodified. The OFL allows redistribution inside a
larger work (here: SysLine, GPL-3.0-only); the fonts themselves stay under
OFL-1.1.
