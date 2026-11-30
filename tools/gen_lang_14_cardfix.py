#!/usr/bin/env python3
"""1.3 C3b review fixes of the card-chase texts (en_us + es_es). Run AFTER tools/gen_lang_14_cardchase.py: these keys
replace some of its texts (and that script carries the same texts, so running both in any order gives the same result).

What each text describes, and where the code does it:
  * tcgshop.empire.sys.mastersets.info / tcgshop.mastersets.info: lategame/mastersets/MasterSets. Reward =
    masterRewardBase + masterRewardShare x the master set's market value (both configurable, so the hub text names no
    fixed share). Claiming seals one copy of every required print (CardExtras.CLAIM_SEAL via
    CollectionService.markOwnedCopy): the copies stay, keep their value, can be sold / traded, but never count for a
    master set again, for anyone. A set without packs (BoosterBox.isDeadSet) only needs the standard prints.
  * tcgshop.ultimate.info / tcgshop.empire.sys.ultimate.info: lategame/ultimate/UltimateChallenge. Claiming seals one
    usable Grade 10 slab of each top card the same way; sealed slabs never count for the challenge again.
  * tcgshop.seal.*: CardExtras.tooltip, the line shown on a sealed copy (%s = the player who claimed).
  * tcgshop.empire.sys.bounties.info: lategame/bounty/BountyBoard. The reward is one of bountyRewardMults x the card's
    market value (default x1 / 1.25 / 1.5 / 2, so it can equal the market value).
  * tcgshop.cases.info / tcgshop.cases.resume: lategame/cases/SealedCases. The opening in progress is saved in the
    Empire data after every box / topper; logging out pauses it and it goes on 5 seconds after the player joins again
    (also after a restart or a crash). resume: %1$s set, %2$s boxes left, %3$s toppers left.
Merges the keys below into en_us.json / es_es.json, keeping the files' line endings.
Usage: python tools/gen_lang_14_cardfix.py
"""
import json
from pathlib import Path

R = Path(__file__).resolve().parent.parent / "common/src/main/resources/assets/tcgshop/lang"

EN = {
    "tcgshop.empire.sys.mastersets.info": "A master set is one copy of every card of a set in every print variant it really has and its packs can give: standard, reverse holo, Poké Ball, Master Ball and the other balls, 1st edition, Shadowless (a set without packs only needs the standard prints). Collect one (graded and error copies count) and claim a big reward for it, once per set: a fixed bonus plus a share of the master set's market value. You keep every card, but the copies you claim with are sealed: they keep their value and can be sold or traded, yet never count for a master set again.",
    "tcgshop.mastersets.info": "Collect one copy of every card of a set in every print variant it really has and its packs can give (the Base Set 4th print is not needed; a set without packs only needs the standard prints). Graded and error copies count; cards in your own General Binder, Personal Binder or inventory count, and nothing is taken. Reward, once per set: %1$s + %2$s of the master set's market value when you claim it. Claiming seals one copy of every print: sealed copies keep their value and can be sold or traded, but never count for a master set again, for anyone.",
    "tcgshop.ultimate.info": "Own a Grade 10 slab of the top card of each of the %1$s sets (the set's most valuable card at its standard print). Any print and any grading brand count, in your own General Binder, Personal Binder or inventory; you keep the slabs. Reward, once: %2$s and a unique, numbered Ultimate Collector's Crown. Claiming seals one Grade 10 slab of each top card: sealed slabs keep their value and can be sold or traded, but never count for the challenge again, for anyone.",
    "tcgshop.empire.sys.ultimate.info": "The ultimate challenge for a collector: own a Grade 10 slab of the top card (the most valuable card) of every set there is. Complete it and claim a fortune and a unique, numbered Ultimate Collector's Crown, announced to the whole server. The slabs you claim with are sealed and never count for the challenge again.",
    "tcgshop.seal.master": "Master set sealed (claimed by %s): no longer counts for master sets",
    "tcgshop.seal.ultimate": "Ultimate challenge sealed (claimed by %s): no longer counts for the challenge",
    "tcgshop.empire.sys.bounties.info": "Post bounties for the cards you want, with a minimum grade and a reward you pick as a multiple of their market value. NPC hunters may bring the card any day (the bigger the reward, the likelier), and any player can fill your bounty at a Bounty Board block with a card from their inventory. Buy Bounty Boards here and hang them where people pass.",
    "tcgshop.cases.info": "A sealed case holds 6 or 12 booster boxes of a set plus case toppers (extra god packs: %1$s in a 6-box case, %2$s in a 12-box case). Right-click it to open it as a show: one box every %3$s seconds, then the toppers; you and the players around you see each box's best pull, and spectators see the case's best pulls. Every card goes into your General Binder. The opening is saved after every box: if you log out (or the server restarts), it goes on when you come back.",
    "tcgshop.cases.resume": "Your case of %1$s goes on in a moment: %2$s box(es) and %3$s topper(s) left.",
}

ES = {
    "tcgshop.empire.sys.mastersets.info": "Un master set es una copia de cada carta de un set en cada variante de impresión que realmente tiene y que puede salir de sus sobres: estándar, reverse holo, Poké Ball, Master Ball y las demás Balls, 1.ª edición, Shadowless (un set sin sobres solo pide las impresiones estándar). Junta uno (las copias gradeadas y las cartas con error cuentan) y reclama un gran premio, una vez por set: un bono fijo más una parte del valor de mercado del master set. Te quedas con todas las cartas, pero las copias con las que reclamas quedan selladas: conservan su valor y se pueden vender o intercambiar, pero ya no cuentan para ningún master set.",
    "tcgshop.mastersets.info": "Junta una copia de cada carta de un set en cada variante de impresión que realmente tiene y que puede salir de sus sobres (la 4.ª impresión del Base Set no hace falta; un set sin sobres solo pide las impresiones estándar). Cuentan las copias gradeadas y con error, en tu propio Binder General, Binder Personal o inventario, y no se lleva ninguna. Premio, una vez por set: %1$s + el %2$s del valor de mercado del master set al reclamarlo. Al reclamar se sella una copia de cada impresión: las copias selladas conservan su valor y se pueden vender o intercambiar, pero ya no cuentan para ningún master set, de nadie.",
    "tcgshop.ultimate.info": "Ten un slab de Grado 10 de la carta top de cada uno de los %1$s sets (la carta más valiosa del set en su impresión estándar). Cuenta cualquier impresión y cualquier marca de gradeo, en tu propio Binder General, Binder Personal o inventario; te quedas con los slabs. Premio, una sola vez: %2$s y una Corona del Coleccionista Definitivo única y numerada. Al reclamar se sella un slab de Grado 10 de cada carta top: los slabs sellados conservan su valor y se pueden vender o intercambiar, pero ya no cuentan para el desafío, de nadie.",
    "tcgshop.empire.sys.ultimate.info": "El desafío máximo de un coleccionista: tener un slab de Grado 10 de la carta top (la más valiosa) de cada set que existe. Complétalo y reclama una fortuna y una Corona del Coleccionista Definitivo única y numerada, anunciada a todo el servidor. Los slabs con los que reclamas quedan sellados y ya no cuentan para el desafío.",
    "tcgshop.seal.master": "Master set sellado (lo reclamó %s): ya no cuenta para master sets",
    "tcgshop.seal.ultimate": "Desafío definitivo sellado (lo reclamó %s): ya no cuenta para el desafío",
    "tcgshop.empire.sys.bounties.info": "Publica recompensas por las cartas que quieres, con un grado mínimo y una recompensa que eliges como un múltiplo de su valor de mercado. Los cazadores NPC pueden traerte la carta cualquier día (cuanto mayor la recompensa, más probable), y cualquier jugador puede cumplir tu recompensa en un Tablón de Recompensas con una carta de su inventario. Compra Tablones aquí y cuélgalos donde pase la gente.",
    "tcgshop.cases.info": "Una caja sellada trae 6 o 12 booster boxes de un set más case toppers (sobres dios extra: %1$s en la caja de 6, %2$s en la de 12). Dale clic derecho para abrirla como un show: una booster box cada %3$s segundos y después los toppers; tú y los jugadores cercanos ven lo mejor de cada booster box, y los espectadores ven los mejores pulls de la caja. Todas las cartas van a tu Binder General. La apertura se guarda después de cada booster box: si te desconectas (o el servidor se reinicia), sigue cuando vuelvas.",
    "tcgshop.cases.resume": "Tu caja de %1$s sigue en un momento: quedan %2$s booster box(es) y %3$s topper(s).",
}

assert EN.keys() == ES.keys(), set(EN) ^ set(ES)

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
