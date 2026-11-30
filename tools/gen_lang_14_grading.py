#!/usr/bin/env python3
"""X4 (1.2.0 fixes): grade texts for decimal grades on top of the owner's whole-grade tables.

What the code does (dev.tcgshop.grading.Grading):
  * roll(): picks a whole grade from MODERN_WHOLE (sets after OLD_YEAR = 2016) or OLD_WHOLE (2016 or earlier),
    then decimalize(): whole grade 1-9 -> g.0-g.9, every tenth equally likely; 10 stays exactly 10.0.
  * the card's age inside its era does not change the odds.
  * rollRestored(): the same roll, but never below the grade the slab had when it was cracked.
  * phone CobbleGrade -> Odds tab: one row per whole grade, newer-sets % with a bar, old-sets % in grey,
    and the share of the jump to Grade 10 ((Grade-1)/9)^3 on the right.
Merges the keys below into en_us.json / es_es.json, keeping the files' line endings.
Usage: python tools/gen_lang_14_grading.py
"""
import json
from pathlib import Path

R = Path(__file__).resolve().parent.parent / "common/src/main/resources/assets/tcgshop/lang"

EN = {
    "tcgshop.grade.odds_modern": "Newer sets",
    "tcgshop.grade.odds_old": "Old sets",
    # %1$s = Grading.OLD_YEAR
    "tcgshop.grade.odds_note": "Each row is a whole Grade. The bar and the white % are the chance for sets released after %1$s (almost every card); the grey column is the chance for sets from %1$s or earlier (old printing). Inside a row the Grade gets a random decimal: 8.0 to 8.9 are all equally likely, and so on for every Grade from 1 to 9; Grade 10 is always exactly 10. The card's age does not change these odds, only whether its set is old or newer. A slab below 5.0 can be cracked with the Grade-Breaking Pliers and sent to the Card Restorer. On the right, how much of the jump to Grade 10 is reached: ((Grade-1)/9)^3. It only counts from Grade 5: below 5.0 the card loses value instead (x0.40 to x0.99, see How it works).",
    "tcgshop.gradeinfo.5": "A = years since release / 25, between 0 and 1 (Base Set 1999 → A = 1; a 2024 card → A = 0.08). Age only counts here, not in scarcity: old cards are worth far more at high Grades. Age does not change the grading odds; only the print era does: sets from 2016 or earlier use the old-sets table and newer sets the newer-sets table (see the Odds tab). Every whole Grade from 1 to 9 then gets a random decimal (.0 to .9, all equally likely); Grade 10 is always exactly 10.",
    # %s = Grading.OLD_YEAR
    "tcgshop.restore.intro": "Card Restorer: send partially damaged cards (cracked with the Grade-Breaking Pliers) to be restored and graded again with a new certificate. The new Grade is rolled exactly like normal grading (the odds of the Odds tab: the newer-sets table, or the old-sets table for sets from %s or earlier, with a random decimal). If that roll is below the Grade the slab had, the card keeps its old Grade instead: never worse. Only cards in your inventory or off hand.",
    "tcgshop.grade.f.stat_ev_tip": "Average of 400 simulated gradings per card with the real odds (the table of its set's era, decimals included). It's an estimate: every grading is random.",
}
ES = {
    "tcgshop.grade.odds_modern": "Sets nuevos",
    "tcgshop.grade.odds_old": "Sets viejos",
    "tcgshop.grade.odds_note": "Cada fila es un Grado entero. La barra y el % blanco son la probabilidad en los sets lanzados después de %1$s (casi todas las cartas); la columna gris es la probabilidad en los sets de %1$s o antes (impresión antigua). Dentro de cada fila el Grado recibe un decimal al azar: del 8.0 al 8.9 todos son igual de probables, y lo mismo con cada Grado del 1 al 9; el Grado 10 siempre es exactamente 10. La antigüedad de la carta no cambia estas probabilidades, sólo importa si su set es viejo o nuevo. Un slab por debajo de 5.0 se puede romper con las Pinzas Rompe-Grado y mandar al Restaurador de cartas. A la derecha, qué parte del salto hasta el Grado 10 se alcanza: ((Grado-1)/9)^3. Sólo cuenta desde el Grado 5: por debajo de 5.0 la carta pierde valor (de x0,40 a x0,99, ver Cómo funciona).",
    "tcgshop.gradeinfo.5": "A = años desde el lanzamiento / 25, entre 0 y 1 (Base Set 1999 → A = 1; una carta de 2024 → A = 0,08). La antigüedad sólo cuenta aquí, no en la escasez: las cartas viejas valen mucho más en Grado alto. La antigüedad no cambia las probabilidades del gradeo; sólo importa la época de impresión: los sets de 2016 o antes usan la tabla de sets viejos y los más nuevos la de sets nuevos (mira la pestaña Probabilidades). Después, cada Grado entero del 1 al 9 recibe un decimal al azar (de .0 a .9, todos igual de probables); el Grado 10 siempre es exactamente 10.",
    "tcgshop.restore.intro": "Restaurador de cartas: manda cartas parcialmente dañadas (rotas con las Pinzas Rompe-Grado) para que las restauren y las gradeen otra vez con un certificado nuevo. El Grado nuevo se sortea igual que en un gradeo normal (las probabilidades de la pestaña Probabilidades: la tabla de sets nuevos, o la de sets viejos para sets de %s o antes, con un decimal al azar). Si esa tirada queda por debajo del Grado que tenía el slab, la carta conserva su Grado anterior: nunca sale peor. Sólo cartas de tu inventario o de tu mano secundaria.",
    "tcgshop.grade.f.stat_ev_tip": "Promedio de 400 gradeos simulados por carta con las probabilidades reales (la tabla de la época de su set, con decimales). Es una estimación: cada gradeo es al azar.",
}

assert EN.keys() == ES.keys()

for f, d in (("en_us.json", EN), ("es_es.json", ES)):
    p = R / f
    raw = p.read_bytes().decode("utf-8")
    crlf = "\r\n" in raw
    j = json.loads(raw)
    j.update(d)
    out = json.dumps(j, ensure_ascii=False, indent=2) + "\n"
    if crlf:
        out = out.replace("\n", "\r\n")
    p.write_bytes(out.encode("utf-8"))
print("ok", len(EN), "keys")
