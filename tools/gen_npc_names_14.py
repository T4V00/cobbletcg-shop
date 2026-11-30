#!/usr/bin/env python3
"""
1.3.5 (F8): NPC full-name pools for entity/NpcIdentity.

Builds common/src/main/resources/data/tcgshop/tcgshop_names/npc_names.json:
  {"version": 1, "cultures": {"us": {"female": [...], "male": [...]}, "latam": {...}, ...}}
with exactly 500 US English, 300 Latin American Spanish, 100 Chinese, 30 Indian, 50 Russian and 100 Japanese full
names (first + last; Chinese ones family name first, e.g. "Wang Li"), half female and half male, all distinct.

Full names are made by pairing common given names with common family names (deterministic seed, every given name
used about equally). A blocklist removes pairings that match well-known real people; Latin American names often
carry two surnames, which also keeps them away from famous combinations.
Usage: python tools/gen_npc_names_14.py
"""
import json
import random
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "common/src/main/resources/data/tcgshop/tcgshop_names/npc_names.json"
SEED = 13_5_0008

# ---------------------------------------------------------------- US English
US_F = """Olivia Emma Ava Sophia Isabella Mia Charlotte Amelia Harper Evelyn Abigail Emily Ella Elizabeth Camila Sofia
Avery Scarlett Victoria Madison Luna Grace Chloe Penelope Layla Riley Zoey Nora Lily Eleanor Hannah Lillian Addison
Aubrey Ellie Stella Natalie Zoe Leah Hazel Violet Aurora Savannah Audrey Brooklyn Bella Claire Skylar Lucy Paisley
Everly Anna Caroline Nova Genesis Emilia Kennedy Samantha Maya Willow Kinsley Naomi Aaliyah Elena Sarah Ariana
Allison Gabriella Alice Madelyn Cora Ruby Eva Serenity Autumn Adeline Hailey Gianna Valentina Isla Eliana Quinn
Nevaeh Ivy Sadie Piper Lydia Alexa Josephine Emery Julia Delilah Arianna Vivian Kaylee Sophie Brielle Madeline
Peyton Rylee Clara Hadley Melanie Mackenzie Reagan Adalynn Liliana Aubree Jade Katherine Isabelle Natalia Raelynn
Maria Athena Ximena Arya Leilani Taylor Faith Rose Kylie Alexandra Mary Margaret Lyla Ashley Amaya Eliza Brianna
Bailey Andrea Khloe Jasmine Melody Iris Isabel Norah Annabelle Valeria Emerson Adalyn Ryleigh Eden Emersyn Anastasia
Kayla Alyssa Juliana Charlie Esther Ariel Cecilia Valerie Alina Molly Reese Aliyah Lilly Parker Finley Morgan
Sydney Jordyn Eloise Trinity Daisy Kimberly Lauren Genevieve Sara Arabella Harmony Elise Remi Teagan Alexis London
Sloane Laila Lucia Diana Juliette Sienna Elliana Londyn Ayla Callie Gracie Josie Amara Jocelyn Daniela Everleigh
Mila Ana Lucille Megan Rachel Jennifer Jessica Amanda Stephanie Nicole Heather Melissa Michelle Tiffany Rebecca
Laura Christina Kelly Erin Amber Danielle Courtney Brittany Kathryn Shannon Lindsey Kristen Holly Wendy Dana""".split()
US_M = """Liam Noah Oliver Elijah William James Benjamin Lucas Henry Alexander Mason Michael Ethan Daniel Jacob Logan
Jackson Levi Sebastian Mateo Jack Owen Theodore Aiden Samuel Joseph John David Wyatt Matthew Luke Asher Carter Julian
Grayson Leo Jayden Gabriel Isaac Lincoln Anthony Hudson Dylan Ezra Thomas Charles Christopher Jaxon Maverick Josiah
Isaiah Andrew Elias Joshua Nathan Caleb Ryan Adrian Miles Eli Nolan Christian Aaron Cameron Ezekiel Colton Luca
Landon Hunter Jonathan Santiago Axel Easton Cooper Jeremiah Angel Roman Connor Jameson Robert Greyson Jordan Ian
Carson Jaxson Leonardo Nicholas Dominic Austin Everett Brooks Xavier Kai Jose Parker Adam Jace Wesley Kayden Silas
Bennett Declan Waylon Weston Evan Emmett Micah Ryder Beau Damian Brayden Gael Rowan Harrison Bryson Sawyer Amir
Kingston Jason Giovanni Vincent Ayden Chase Myles Diego Nathaniel Legend Jonah River Tyler Cole Braxton George Milo
Zachary Ashton Luis Jasper Kaiden Adriel Gavin Bentley Calvin Zion Juan Maxwell Max Ryker Carlos Emmanuel Jayce
Lorenzo Ivan Jude August Kevin Malachi Elliott Rhett Kyle Brian Eric Steven Kenneth Timothy Jeffrey Gregory Scott
Patrick Raymond Dennis Jerry Tyrone Derek Travis Shawn Marcus Bradley Trevor Corey Dustin Garrett Spencer Grant
Mitchell Wade Clayton Dalton Tanner Brady Colin Preston Reid Tucker Shane Brent Darren Russell Curtis Craig Gordon
Douglas Keith Lance Neil Phillip Randall Victor Allen Glenn Martin Todd Drew Seth Troy Jared Casey Devin Dean""".split()
US_L = """Smith Johnson Williams Brown Jones Miller Davis Wilson Anderson Thomas Taylor Moore Jackson Martin Thompson
White Harris Clark Lewis Robinson Walker Young Allen King Wright Scott Hill Green Adams Nelson Baker Hall Campbell
Mitchell Carter Roberts Phillips Evans Turner Parker Collins Edwards Stewart Morris Murphy Cook Rogers Morgan Cooper
Peterson Bailey Reed Kelly Howard Cox Ward Richardson Watson Brooks Wood Bennett Gray Hughes Price Sanders Myers Long
Ross Foster Powell Jenkins Perry Russell Sullivan Bell Coleman Butler Henderson Barnes Fisher Henry Graham Hamilton
Wallace Cole West Stone Hayes Gibson Ellis Murray Ford Marshall Owens McDonald Kennedy Wells Dixon Robertson Black
Daniels Palmer Mills Nichols Grant Knight Ferguson Rose Hunt Holmes Rice Hunter Warren Freeman Webb Tucker Porter
Crawford Boyd Mason Olson Simpson Lane Fox Riley Armstrong Carpenter Weaver Greene Lawrence Elliott Chapman Spencer
Dunn Hudson Pearson Hart Andrews Harper Fields Gordon Burke Bishop Lynch Ryan Dean Hoffman Schmidt Wagner Becker
Hansen Larson Lindgren Nolan Kerr Doyle Fleming Walsh Brennan Gallagher Quinn Shaw Holland Barrett Wheeler Lambert
Harmon Bryant Caldwell Garrett Reynolds Burton Hawkins Sutton Whitaker Bradford Whitfield Prescott Langley Kessler
Thornton McCarthy Donovan Hendricks Ingram Lowe Mercer Pruitt Ramsey Sinclair Townsend Vaughn Wolfe Yates""".split()

# ---------------------------------------------------------------- Latin American Spanish
LA_F = """María Guadalupe Lucía Sofía Valentina Camila Ximena Daniela Mariana Gabriela Fernanda Andrea Paola Valeria
Natalia Carolina Alejandra Diana Adriana Claudia Patricia Verónica Mónica Lorena Rosa Ana Luisa Leticia Yolanda Norma
Gloria Silvia Elena Marisol Araceli Rocío Brenda Karla Karina Liliana Graciela Esperanza Dulce Paloma Itzel Nayeli
Citlali Yesenia Maricela Martha Teresa Josefina Catalina Juliana Manuela Isidora Javiera Francisca Antonella Agustina
Florencia Micaela Constanza Macarena Romina Milagros Rosario Soledad Pilar Celeste Jimena Renata Regina Abril Luciana
Melissa Estefanía Tatiana Vanesa Fabiola Marcela Lourdes Margarita Maribel Mayra Belén Aurora Perla Jazmín Esmeralda
Noemí Ángela Isabel Mercedes Tania Delfina Candela Aitana Maite Estela Susana Ofelia Elisa Rebeca Viviana Yuliana""".split()
LA_F += ["María José", "Ana Sofía", "María Fernanda", "Luz María", "Ana Lucía", "María Elena", "Rosa María"]
LA_M = """José Juan Luis Carlos Jorge Miguel Francisco Antonio Alejandro Manuel Ricardo Fernando Eduardo Roberto Javier
Pedro Rafael Sergio Raúl Arturo Andrés Héctor Mario Enrique Alberto Gerardo Óscar Ramón Víctor Daniel Martín Diego
Pablo Rubén Hugo Gustavo Armando Alfredo Ernesto Guillermo Salvador Rodrigo Mauricio Gabriel Felipe Ignacio Joaquín
Tomás Matías Nicolás Sebastián Santiago Mateo Emiliano Julián Lautaro Facundo Agustín Gonzalo Esteban Cristian Iván
Marcelo Hernán Leandro Ezequiel Franco Bruno Benjamín Vicente Maximiliano Renato Damián Leonardo Emilio Octavio
Ulises Efraín Rogelio Gilberto Humberto Ramiro Fabián Federico Horacio Néstor Orlando Osvaldo Saúl Valentín Wilson
Edwin Freddy Wilmer Darío Elías Camilo César Cristóbal Dante Edgar Ismael Jairo Mariano Patricio Uriel Tadeo""".split()
LA_M += ["José Luis", "Juan Carlos", "Luis Fernando", "Miguel Ángel", "José Antonio", "Juan Pablo", "Juan José"]
LA_L = """García Hernández Martínez López González Rodríguez Pérez Sánchez Ramírez Torres Flores Rivera Gómez Díaz Cruz
Morales Reyes Gutiérrez Ortiz Chávez Ramos Ruiz Mendoza Álvarez Castillo Jiménez Vargas Romero Herrera Medina Aguilar
Moreno Castro Guzmán Vázquez Rojas Silva Mejía Salazar Delgado Contreras Espinoza Peña Soto Navarro Cabrera Campos
Fuentes Vega Cortés Ríos Sandoval Domínguez Acosta Paredes Figueroa Molina Carrillo Miranda Ibarra Cárdenas Valencia
Orozco Muñoz Bravo Pacheco Quintero Zúñiga Velásquez Cano Arias Ochoa Galindo Barrios Benítez Cuevas Villalobos
Montoya Osorio Quispe Mamani Huamán Condori Restrepo Londoño Giraldo Valdés Araya Fernández Sosa Duarte Benavides
Solís Rosales Maldonado Trujillo Calderón Aguirre Bustos Zamora Lozano Serrano Montes Esquivel Ponce Tapia Robles
Cervantes Becerra Salinas Navarrete Escalante Villanueva Bermúdez Arellano Leyva Sotelo Mora Corona Lara Pineda
Olvera Rangel Cisneros Cordero Gallegos Meléndez Pizarro Toledo Vera Mercado Saavedra Bustamante Carvajal Ledesma
Palacios Rentería Urrutia Valdivia Zapata Uribe Arroyo Godoy Quiroga Sepúlveda Henao Cifuentes Alarcón Barrera""".split()

# ---------------------------------------------------------------- Chinese (family name first)
ZH_L = """Wang Li Zhang Liu Chen Yang Huang Zhao Wu Zhou Xu Sun Ma Zhu Hu Guo He Gao Lin Luo Zheng Liang Xie Song
Tang Han Feng Deng Cao Peng Zeng Xiao Tian Dong Pan Yuan Cai Jiang Yu Du Ye Cheng Wei Su Lü Ding Ren Lu Yao Shen""".split()
ZH_F = """Xiaomei Lihua Yuting Meiling Jingyi Xinyi Yuxin Shuang Huimin Qian Yan Ying Lan Fang Hong Xue Jia Wenjing
Ruoxi Yawen Shuyi Jiayi Mengyao Siqi Xiaoling Hui Na Ting Dan Lili Yun Qing Chunhua Guiying Xiuying Yuhan Zixuan
Shiyu Keyi Yiran Xinran Anqi Yutong Jiaxin Wanting Yijun Meihua Suyin Liqin Haiyan Qiaoling""".split()
ZH_M = """Wei Jian Hao Ming Jun Lei Tao Qiang Bo Chao Gang Peng Yong Bin Hui Xin Jie Tian Feng Long Haoran Yuxuan
Zihao Junjie Yichen Zhiwei Jianhua Guoqiang Wenbo Haoyu Jinhai Shengli Zhenyu Kai Yang Lin Dong Hai Jianguo Xiaobo
Rui Zhihao Chengxu Mingyu Weijie Guangming Dehua Jiahao Boyang Yunfei""".split()

# ---------------------------------------------------------------- Indian (hand-paired, 15 + 15)
IN_F = ["Priya Iyer", "Ananya Reddy", "Kavya Nair", "Divya Patel", "Meera Kulkarni", "Lakshmi Pillai",
        "Shreya Banerjee", "Pooja Mehta", "Neha Agarwal", "Aditi Desai", "Riya Menon", "Sneha Joshi",
        "Ishita Mukherjee", "Nandini Rao", "Tanvi Saxena"]
IN_M = ["Arjun Mehta", "Rohan Iyer", "Vikram Reddy", "Aditya Nair", "Karthik Pillai", "Rahul Desai",
        "Siddharth Kulkarni", "Anil Agarwal", "Suresh Patel", "Manoj Verma", "Nikhil Chatterjee", "Pranav Joshi",
        "Ravi Menon", "Deepak Mishra", "Arnav Bose"]

# ---------------------------------------------------------------- Russian (surnames in male form; female forms derived)
RU_F = """Anna Maria Elena Olga Tatiana Natalia Irina Svetlana Ekaterina Yulia Anastasia Daria Polina Ksenia Alina
Viktoria Sofia Valeria Marina Galina Lyudmila Vera Nadezhda Larisa Yana Veronika Zoya Alyona Kristina Margarita""".split()
RU_M = """Ivan Dmitry Sergei Alexei Nikolai Mikhail Andrei Pavel Vladislav Konstantin Maxim Artyom Kirill Yegor
Roman Oleg Igor Viktor Boris Grigory Timofei Stanislav Vadim Gleb Denis Ilya Matvei Fyodor Leonid Arkady""".split()
RU_L = """Ivanov Smirnov Kuznetsov Sokolov Lebedev Kozlov Novikov Morozov Petrov Volkov Solovyov Vasiliev Zaitsev
Semyonov Golubev Vinogradov Bogdanov Vorobyov Fyodorov Mikhailov Belyaev Tarasov Belov Komarov Orlov Kiselyov
Makarov Andreyev Kovalyov Ilyin Gusev Titov Kuzmin Kudryavtsev Baranov Kulikov Alexeyev Stepanov Yakovlev Sorokin
Sergeyev Zakharov Borisov Gerasimov Ponomaryov Grigoriev Lazarev Nikitin Frolov Zhukov Krylov Sobolev Denisov""".split()

# ---------------------------------------------------------------- Japanese (given name first)
JA_F = """Yui Aoi Hina Sakura Yuna Mei Rin Miyu Saki Haruka Nanami Yuka Ayaka Misaki Natsuki Kaede Mio Riko Akari
Honoka Chihiro Asuka Emi Kana Momoka Nozomi Rina Sayaka Tomoko Yoko Keiko Megumi Naoko Yumiko Kumiko Eriko Mayumi
Ayumi Kaori Noriko Hitomi Shiori Airi Kokoro Hikari Kotone Mariko Fumiko Hanae Chiyo""".split()
JA_M = """Haruto Sota Yuto Riku Ren Hinata Minato Kaito Daiki Takumi Shota Kenta Ryota Yuki Daisuke Hiroshi Takeshi
Kenji Makoto Kazuki Shun Taiga Sora Itsuki Yamato Koki Naoki Tatsuya Masato Ryo Kohei Yusuke Tomoya Akira Hayato
Kazuo Tetsuya Shinji Toshiro Goro Isamu Jiro Kenichi Noboru Osamu Ryuji Seiji Tadashi Yoshio Hideaki""".split()
JA_L = """Sato Suzuki Takahashi Tanaka Watanabe Ito Yamamoto Nakamura Kobayashi Kato Yoshida Yamada Sasaki Yamaguchi
Matsumoto Inoue Kimura Hayashi Shimizu Yamazaki Mori Abe Ikeda Hashimoto Ishikawa Ogawa Okada Hasegawa Kondo Fujita
Goto Okamoto Murakami Endo Aoki Sakamoto Fujii Nishimura Fukuda Ota Miura Takeuchi Nakano Harada Matsuda Ono
Kaneko Nakajima Fujiwara Morita""".split()

# Well-known real people a random pairing could hit (lowercase, exact full name).
BLOCK = {s.lower() for s in """
Michael Jordan|Michael Jackson|Michael Johnson|Michael Phelps|Michael Moore|Michael Scott|Taylor Swift|Emma Watson
Emma Stone|Emma Roberts|Emma Thompson|Jennifer Lopez|Jennifer Lawrence|Jennifer Hudson|Will Smith|Adam Smith|Sam Smith
Joseph Smith|Robert Smith|Jaden Smith|Anna Nicole Smith|Emmitt Smith|John Williams|Robin Williams|Serena Williams
Dwayne Johnson|Jack Johnson|Robert Johnson|James Brown|Chris Brown|Bobby Brown|Dan Brown|Charlie Brown|Gordon Brown
Tom Jones|Norah Jones|Quincy Jones|Grace Jones|James Taylor|Elizabeth Taylor|Zachary Taylor|Roger Taylor|Demi Moore
Mandy Moore|Roger Moore|Julia Roberts|Jimmy Carter|John Carter|Nick Carter|Harrison Ford|Henry Ford|Gerald Ford|Tom Ford
John Lewis|Carl Lewis|Jerry Lewis|Ryan Reynolds|Steve Martin|George Martin|Ricky Martin|Dean Martin|Chris Martin
Paul Allen|Tim Allen|Woody Allen|Ethan Allen|Kevin James|Paul Walker|Alice Walker|James Wood|Elijah Wood|Natalie Wood
Jack White|Betty White|Barry White|Shaun White|Owen Wilson|Luke Wilson|Rebel Wilson|Brian Wilson|Russell Wilson
Sharon Stone|Oliver Stone|Adam Scott|Walter Scott|Ridley Scott|Neil Armstrong|Lance Armstrong|Louis Armstrong
Paul Young|Neil Young|Angus Young|Steve Young|Grace Kelly|Gene Kelly|Megan Fox|Kate Hudson|Rock Hudson|Meg Ryan
Paul Ryan|Nolan Ryan|Ashley Graham|Billy Graham|Lauren Graham|Heather Graham|Amy Adams|John Adams|Samuel Adams
Bryan Adams|Ryan Adams|Tyler Perry|Katy Perry|Matthew Perry|Luke Perry|Chris Rock|John Wayne|Peter Parker
Charlie Parker|Steve Rogers|Kenny Rogers|Fred Rogers|Logan Paul|Chris Paul|Dylan Thomas|Clarence Thomas|Jack Black
Rebecca Black|Miles Davis|Bette Davis|Viola Davis|Geena Davis|Angela Davis|Jessica Simpson|Ashley Simpson
Morgan Freeman|Martin Freeman|Lucy Hale|Nathan Hale|James Dean|Ed Harris|Kevin Hart|Dean Martin|Elliott Smith
Harper Lee|Grace Hopper|Sarah Palin|Sarah Connor|John Connor|Kevin Durant|Henry Cavill|Kelly Clarkson|Anna Kendrick
Jack Nicholson|Ella Fitzgerald|Holly Hunter|Ryan Murphy|Eddie Murphy|Jack Ryan|Kevin Bacon|Tom Cook|Tim Cook
James Cook|Natalie Portman|Ruby Rose|Jordan Peterson|Adam Sandler|Brooklyn Beckham|Victoria Beckham|Morgan Wallen
Luke Bryan|Kobe Bryant|Lincoln Hall|Jason Bell|Kristen Bell|Grant Hill|Faith Hill|Lauryn Hill|Damon Hill
Scott Hall|Daryl Hall|Monty Hall|Joshua Bell|Gordon Ramsey|Amy Ryan|Ryan Gordon|Jeff Gordon|Christopher Lee
Diego Rivera|Carlos Rivera|Jenni Rivera|Pablo Escobar|Selena Gómez|Fernando Torres|Diego Torres|Sergio Ramos
Jorge Ramos|Pedro Sánchez|Joaquín Sánchez|Hugo Sánchez|Hugo Chávez|Julio Chávez|Felipe Calderón|Alberto Fernández
Cristina Fernández|Vicente Fernández|Alejandro Fernández|Pedro Fernández|Enzo Fernández|Matías Fernández
Daniel Ortega|Pedro Castillo|Celia Cruz|Penélope Cruz|Mónica Cruz|Lautaro Martínez|Emiliano Martínez
Julián Álvarez|Saúl Álvarez|Luis Díaz|Yolanda Díaz|Jorge Campos|Miguel Herrera|Héctor Herrera|Guillermo Ochoa
Lorena Ochoa|Mario Moreno|Verónica Castro|Cristian Castro|Fidel Castro|Raúl Castro|Laura Flores|Lola Flores
Antonio Orozco|Pablo López|Alejandra Guzmán|Mercedes Sosa|Felipe González|Fernando González|Raúl González
José Luis Rodríguez|James Rodríguez|Michelle Rodríguez|Gina Rodríguez|Robert Rodríguez|Rodrigo Hernández
Javier Hernández|Natalia Jiménez|Raúl Jiménez|Rafael Benítez|Marcelo Ríos|Elías Figueroa|Esteban Gutiérrez
Sergio Pérez|Ángela Aguilar|Rafael Márquez|Juan Pablo Montoya|Gael García|Gabriel García|Andrés Guardado
Carlos Vela|Carlos Santana|Pedro Pascal|Luis Suárez|Diego Luna|Arturo Vidal|Rosario Castellanos|María Félix
Gloria Estefan|Juan Gabriel|Leonel García|Gerardo Ortiz|Adolfo Suárez|Iván Duque|Gustavo Petro|Evo Morales
Eva Perón|Juan Perón|Ernesto Guevara|Benito Juárez|Simón Bolívar|Emiliano Zapata|Juan Manuel Santos|Álvaro Uribe
Yao Ming|Li Na|Liu Yang|Wang Fei|Li Bing|Li Ning|Sun Yang|Ma Long|Lang Lang|Liu Xiang|Lin Dan|Ma Yun|Gong Li
Zhou Xun|Zhao Wei|Yang Mi|Lu Han|Xi Jinping|Li Keqiang|Hu Jintao|Wen Jiabao|Li Bai|Du Fu|Mo Yan|Lu Xun|Wang Yi
Li Qiang|Yang Liwei|Wang Yaping|Zhang Yimou|Zhang Ziyi|Liu Yifei|Zhou Jielun|Deng Yaping|Guo Jingjing|Zhang Yong
Wang Jianlin|Li Jian|Liu Wei|Zhang Jie|Li Yan|Zhang Yan|Han Han|Zhu Ting|Chen Long|Lin Feng|Wang Hao|Sun Li
Huang Bo|Deng Chao|Hu Ge|Yang Yang|Zheng Kai|Chen Kun|Wu Jing|Li Chen|Feng Gang|Tang Wei|Gao Yuanyuan
Ken Watanabe|Naomi Osaka|Ichiro Suzuki|Hayao Miyazaki|Akira Kurosawa|Haruki Murakami|Takashi Murakami
Satoshi Tajiri|Shigeru Miyamoto|Satoru Iwata|Junichi Masuda|Ken Sugimori|Hideo Kojima|Akira Toriyama
Rumiko Takahashi|Naoko Takeuchi|Ayumi Hamasaki|Shinzo Abe|Taro Aso|Takeshi Kitano|Takuya Kimura|Yuki Kato
Daisuke Matsuzaka|Kenta Maeda|Keisuke Honda|Shinji Kagawa|Kaori Sakamoto|Hiroshi Tanaka|Makoto Shinkai
Yoko Ono|Mao Asada|Yuzuru Hanyu|Kei Nishikori|Masato Yoshida|Ryo Ishikawa|Kenji Mizoguchi|Kazuo Ishiguro
Hikaru Utada|Riko Murakami|Kohei Uchimura|Ai Fukuhara|Tomoko Kawase|Megumi Hayashibara|Yuki Kaji|Kana Hanazawa
Ryota Ohsuga|Yoshida Yoshio|Hiroshi Abe|Hiroshi Fujiwara|Daisuke Ono|Kenichi Suzuki|Jiro Ono|Yuka Kato|Mei Nagano
Maria Sharapova|Anna Kournikova|Yuri Gagarin|Valentina Tereshkova|Boris Yeltsin|Mikhail Gorbachev|Ivan Pavlov
Anna Pavlova|Sergei Korolev|Alexei Leonov|Lev Yashin|Andrei Rublev|Pavel Durov|Sergei Brin|Mikhail Kalashnikov
Sergei Ivanov|Alexander Popov|Ivan Petrov|Viktor Petrov|Vladislav Tretiak|Igor Larionov|Pavel Bure|Ilya Kovalchuk
Alexei Kovalev|Sergei Fedorov|Andrei Kirilenko|Elena Dementieva|Svetlana Kuznetsova|Anastasia Myskina
Daria Kasatkina|Yulia Lipnitskaya|Evgenia Medvedeva|Alina Zagitova|Irina Slutskaya|Tatiana Navka|Yelena Isinbayeva
Mikhail Zhukov|Georgy Zhukov|Ivan Krylov|Igor Krylov|Sergei Lavrov|Dmitry Medvedev|Oleg Tinkov|Ivan Sorokin
Vladimir Sorokin|Kirill Serebrennikov|Dmitry Bilan|Andrei Arshavin|Igor Akinfeev|Roman Pavlyuchenko|Fyodor Smolov
Rohit Sharma|Anushka Sharma|Ananya Pandey|Ravi Shankar|Vikram Seth|Anil Kapoor|Rahul Dravid|Karthik Iyer
""".replace("\n", "|").split("|") if s.strip()}

KNOWN_FIXED = {"don aurelio", "vinnie vex", "nana rosa", "timmy turbo", "dr. margarita", "gus grumble",
               "chad flipson", "luna star", "barnaby brine", "madame noir"}


def ru_female(last):
    if last.endswith(("ov", "ev", "ëv", "in", "yn")):
        return last + "a"
    if last.endswith("sky"):
        return last[:-3] + "skaya"
    return last


def pair(rng, firsts, lasts, count, fmt, taken, max_len=30):
    """count distinct full names: given names cycled in shuffled rounds so each is used about equally."""
    firsts, out = list(dict.fromkeys(firsts)), []
    guard = 0
    while len(out) < count:
        order = firsts[:]
        rng.shuffle(order)
        for f in order:
            if len(out) >= count:
                break
            for _ in range(40):
                n = fmt(f, rng)
                w = n.lower().split()
                if any(a == b for a, b in zip(w, w[1:])) or n.lower() in taken or n.lower() in BLOCK or n.lower() in KNOWN_FIXED or len(n) > max_len:
                    continue
                taken.add(n.lower())
                out.append(n)
                break
        guard += 1
        if guard > 200:
            raise SystemExit(f"could not build {count} names")
    return out


def main():
    rng = random.Random(SEED)
    taken = set()
    cultures = {}

    us_last = list(dict.fromkeys(US_L))
    cultures["us"] = {s: pair(rng, fs, us_last, 250, lambda f, r: f"{f} {r.choice(us_last)}", taken)
                      for s, fs in (("female", US_F), ("male", US_M))}

    la_last = list(dict.fromkeys(LA_L))

    def la(f, r):
        a = r.choice(la_last)
        if r.random() < 0.45 and " " not in f:  # two surnames, as on Latin American IDs
            b = r.choice(la_last)
            if b != a:
                return f"{f} {a} {b}"
        return f"{f} {a}"
    cultures["latam"] = {s: pair(rng, fs, la_last, 150, la, taken) for s, fs in (("female", LA_F), ("male", LA_M))}

    zh_last = list(dict.fromkeys(ZH_L))
    cultures["chinese"] = {s: pair(rng, fs, zh_last, 50, lambda f, r: f"{r.choice(zh_last)} {f}", taken)
                           for s, fs in (("female", ZH_F), ("male", ZH_M))}

    for n in IN_F + IN_M:
        if n.lower() in taken or n.lower() in BLOCK:
            raise SystemExit(f"duplicate/blocked Indian name {n}")
        taken.add(n.lower())
    cultures["indian"] = {"female": IN_F, "male": IN_M}

    ru_last = list(dict.fromkeys(RU_L))
    cultures["russian"] = {
        "female": pair(rng, RU_F, ru_last, 25, lambda f, r: f"{f} {ru_female(r.choice(ru_last))}", taken),
        "male": pair(rng, RU_M, ru_last, 25, lambda f, r: f"{f} {r.choice(ru_last)}", taken)}

    ja_last = list(dict.fromkeys(JA_L))
    cultures["japanese"] = {s: pair(rng, fs, ja_last, 50, lambda f, r: f"{f} {r.choice(ja_last)}", taken)
                            for s, fs in (("female", JA_F), ("male", JA_M))}

    expect = {"us": 500, "latam": 300, "chinese": 100, "indian": 30, "russian": 50, "japanese": 100}
    allnames = []
    for k, want in expect.items():
        c = cultures[k]
        got = len(c["female"]) + len(c["male"])
        if got != want:
            raise SystemExit(f"{k}: {got} names, expected {want}")
        allnames += c["female"] + c["male"]
    if len({n.lower() for n in allnames}) != len(allnames):
        raise SystemExit("duplicate names")
    for k in cultures:
        cultures[k] = {"female": sorted(cultures[k]["female"]), "male": sorted(cultures[k]["male"])}

    OUT.parent.mkdir(parents=True, exist_ok=True)
    data = {"_comment": "1.3.5 (F8): NPC full names, generated by tools/gen_npc_names_14.py. Picked by culture "
                        "weight (config/tcgshop.json npcNameWeights); the sex follows the list the name is in.",
            "version": 1, "cultures": cultures}
    OUT.write_text(json.dumps(data, ensure_ascii=False, indent=1) + "\n", encoding="utf-8", newline="\n")
    print(f"wrote {OUT} ({len(allnames)} names: " + ", ".join(f"{k} {v}" for k, v in expect.items()) + ")")


if __name__ == "__main__":
    main()
