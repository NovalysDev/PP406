package com.cockpit406.diagnostic;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Explication en clair d'un défaut, à partir du libellé du calculateur (demande du propriétaire du 07/12/2026 :
 * « je veux un descriptif des défauts complet »). Le libellé vient des tables PSA relevées dans PP2000 ; l'explication,
 * elle, est écrite par PP406 avec des connaissances générales de mécanique et d'électricité automobile : ce n'est pas une
 * notice Peugeot, aucune valeur de calculateur n'est inventée ici. Lecture seule : rien n'est envoyé à la voiture.
 *
 * Construction : organe reconnu dans le libellé (rôle, conduite, contrôles), type de défaut (fil coupé, court-circuit,
 * valeur incohérente, signal absent, butée…) et état (fugitif ou permanent).
 */
public final class FaultExplanations {
    private FaultExplanations() {}

    public static final class Explanation {
        /** Une phrase courte, affichée sous le code dans la liste. */
        public final String brief;
        /** Parties de la page de détail : {titre, texte}. */
        public final List<String[]> sections;
        /** Vrai quand un organe a été reconnu dans le libellé. */
        public final boolean known;
        Explanation(String brief, List<String[]> sections, boolean known) { this.brief = brief; this.sections = sections; this.known = known; }
        /** Tout le texte, parties séparées par une ligne vide. */
        public String full() {
            StringBuilder out = new StringBuilder();
            for (String[] s : sections) { if (out.length() > 0) out.append("\n\n"); out.append(s[0]).append('\n').append(s[1]); }
            return out.toString();
        }
    }
    /** Remarque ajoutée à chaque explication. */
    public static final String SOURCE = "Explication écrite par PP406 à partir du libellé du calculateur (connaissances générales de mécanique) : "
        + "ce n’est pas une notice Peugeot. Contrôler avant de remplacer une pièce.";

    /** Organe : motifs (minuscules sans accents), nom, rôle, conduite, contrôles ; module = "" pour tous. */
    private static final class Part {
        final String module, name, role, drive; final String[] patterns, checks;
        Part(String module, String[] patterns, String name, String role, String drive, String... checks) {
            this.module = module; this.patterns = patterns; this.name = name; this.role = role; this.drive = drive; this.checks = checks;
        }
    }

    private static String[] p(String... patterns) { return patterns; }

    private static final String WIRING = "Connecteur de l’organe et du calculateur : broches oxydées, verrou cassé, connecteur mal enfoncé.";
    private static final String HARNESS = "Faisceau : fil frotté, pincé, rongé ou cassé, surtout aux endroits qui bougent (moteur, portes, sièges).";
    private static final String AIRBAG_SAFETY = "Sécurité : ne jamais mesurer un allumeur d’airbag ou de prétensionneur à l’ohmmètre (risque de déclenchement). "
        + "Contact coupé, batterie débranchée et quelques minutes d’attente avant de toucher aux connecteurs jaunes.";
    private static final String AIRBAG_DRIVE = "La voiture roule normalement, mais cet élément risque de ne pas se déclencher en cas de choc : à faire réparer sans attendre.";
    private static final String CLIMATE_DRIVE = "Aucun danger mécanique. Seuls le confort et le désembuage peuvent être moins bons : ne pas rouler si le pare-brise reste embué.";
    private static final String AUTO_GEARBOX_DRIVE = "La boîte peut passer en mode secours (rapport bloqué, passages brutaux) : rouler doucement jusqu’au garage, sans tracter ni forcer.";

    private static final Part[] PARTS = {
        // --- Airbags et prétensionneurs (calculateur airbag) ---
        new Part("airbag", p("declenchement"), "collision enregistrée",
            "Le calculateur airbag a enregistré un déclenchement (choc).",
            "Les coussins ou prétensionneurs déjà déclenchés ne protègent plus : à faire contrôler et remplacer.",
            "Après un déclenchement, le calculateur airbag et les éléments déclenchés se remplacent ; il ne s’efface pas.", AIRBAG_SAFETY),
        new Part("airbag", p("temoin"), "témoin airbag du combiné",
            "Le voyant airbag du combiné prévient le conducteur d’un défaut du système.",
            "Les airbags peuvent fonctionner, mais un futur défaut ne serait plus signalé.",
            "Voyant ou ampoule du combiné, connecteur à l’arrière du combiné.", HARNESS),
        new Part("airbag", p("pretensionneur", "ceinture"), "prétensionneur de ceinture",
            "Charge pyrotechnique qui tend la ceinture au moment du choc.",
            AIRBAG_DRIVE,
            "Connecteur jaune du prétensionneur (souvent au pied du siège ou du montant) : siège déplacé, fil tiré.", AIRBAG_SAFETY),
        new Part("airbag", p("lateral"), "airbag latéral (dans le siège)",
            "Coussin logé dans le dossier du siège avant.",
            AIRBAG_DRIVE,
            "Connecteur jaune sous le siège : très souvent en cause après un démontage ou un réglage de siège.", AIRBAG_SAFETY),
        new Part("airbag", p("conducteur"), "airbag conducteur (volant)",
            "Coussin logé dans le volant, relié au calculateur par le contacteur tournant (ruban) sous le volant.",
            AIRBAG_DRIVE,
            "Contacteur tournant (ruban) sous le volant : cause très fréquente d’un « circuit ouvert » sur cet âge de voiture.",
            "Connecteur jaune derrière le coussin et sous la colonne de direction.", AIRBAG_SAFETY),
        new Part("airbag", p("passager"), "airbag passager (planche de bord)",
            "Coussin logé dans la planche de bord, côté passager.",
            AIRBAG_DRIVE,
            "Connecteur jaune derrière la boîte à gants ou sous la planche.", AIRBAG_SAFETY),
        new Part("airbag", p("allumeur"), "allumeur d’airbag",
            "Allumeur pyrotechnique qui déclenche un coussin ou un prétensionneur.",
            AIRBAG_DRIVE, "Connecteurs jaunes de l’élément concerné.", AIRBAG_SAFETY),

        // --- Alimentation électrique (tous calculateurs) ---
        new Part("", p("tension batterie", "basse tension", "alimentation en + apc", "+ apc", "alternateur", "tension d'alimentation"), "tension batterie vue par le calculateur",
            "Le calculateur surveille la tension qu’il reçoit (batterie et alternateur) : il en a besoin pour calculer l’injection, l’allumage et ses commandes.",
            "On peut rouler : le calculateur corrige lui-même. Si le défaut revient souvent, la batterie ou la charge faiblit et une panne de démarrage peut suivre.",
            "Batterie au repos, moteur arrêté depuis un moment : vers 12,5 V ou plus ; moins de 12,2 V = batterie déchargée ou fatiguée.",
            "Au démarrage : la tension ne doit pas s’effondrer (une batterie faible descend très bas, surtout par grand froid).",
            "Moteur tournant : environ 13,5 à 14,5 V aux bornes ; sinon contrôler alternateur, courroie et régulateur.",
            "Cosses de batterie serrées et propres, tresses de masse moteur-caisse et batterie-caisse.",
            "Un démarrage aux câbles, une batterie débranchée ou rechargée peuvent laisser ce défaut en mémoire sans panne réelle.",
            "Dans PP406 : la tension « Batterie » des valeurs et le témoin batterie entre les compteurs."),
        // --- Moteur essence et diesel ---
        new Part("climate", p("thermistance eau", "sonde eau"), "température d’eau pour le chauffage",
            "La climatisation régulée utilise la température d’eau pour ne pas souffler froid tant que le moteur chauffe.",
            CLIMATE_DRIVE, WIRING, HARNESS),
        new Part("", p("alimentation capteurs", "alimentation des capteurs"), "alimentation des capteurs",
            "Le calculateur fournit une tension de référence (en général 5 V) à plusieurs capteurs à la fois.",
            "Plusieurs capteurs peuvent être faux en même temps : mode secours probable. Rouler doucement.",
            "Un seul capteur ou fil en court-circuit peut faire tomber l’alimentation de tous : débrancher les capteurs un par un.", WIRING, HARNESS),
        new Part("", p("relais alimentation", "relais d'alimentation", "relais principal", "power latch", "sortie alimentation actionneurs"), "relais d’alimentation du calculateur",
            "Il alimente le calculateur et les actionneurs, et reste collé un moment après la coupure du contact pour finir les mémorisations.",
            "Selon la gravité : démarrages difficiles, calages, ou moteur qui ne démarre plus.", "Relais et son support, fusibles.", WIRING),
        new Part("", p("relais double", "relais pompe", "relais multifonction", "relai double"), "relais double (alimentation injection et pompe)",
            "Le relais double alimente le calculateur moteur, les injecteurs, la pompe à essence et des capteurs.",
            "Selon la gravité : démarrages difficiles, calages ou moteur qui ne démarre plus.",
            "Relais double et son connecteur (soudures fêlées dans le relais : panne classique chez PSA à cet âge).", "Fusibles de l’injection.", WIRING),
        new Part("", p("thermistance eau", "sonde eau", "temperature eau", "temperature d'eau", "tempterature d'eau", "temperature liquide", "temperature moteur"), "sonde de température d’eau moteur",
            "Elle dit au calculateur si le moteur est froid ou chaud : enrichissement au démarrage, ralenti, avance et commande du ventilateur.",
            "On peut rouler, mais en mode secours le ventilateur tourne souvent en permanence ; démarrage, ralenti et consommation peuvent être moins bons.",
            "Dans PP406, moteur froid : la température d’eau doit être proche de la température extérieure.", WIRING,
            "Sonde elle-même (elle vieillit) et niveau de liquide de refroidissement."),
        new Part("", p("thermistance air", "temperature air d'admission", "air d'admission", "temperature d'air"), "sonde de température d’air d’admission",
            "Elle mesure la température de l’air aspiré pour corriger le mélange et l’avance.",
            "On peut rouler : le calculateur prend une valeur de secours ; léger effet sur la consommation.",
            "Dans PP406 : la température d’air doit être proche de l’extérieur moteur froid.", WIRING),
        new Part("", p("pression tubulure", "pression collecteur", "pression d'admission", "pression admission"), "capteur de pression d’admission",
            "Sur ces moteurs sans débitmètre, c’est lui qui dit au calculateur combien d’air entre : il sert au calcul de l’essence injectée.",
            "Le moteur passe en mode secours : à-coups, perte de puissance, consommation en hausse. Rouler doucement jusqu’à la réparation.",
            "Durite de dépression du capteur : fendue, débranchée ou bouchée.", "Dans PP406, contact mis moteur arrêté : environ 1 000 mbar ; au ralenti chaud : nettement moins.", WIRING),
        new Part("", p("papillon motorise", "boitier papillon", "butees papillon"), "boîtier papillon motorisé",
            "Le papillon est ouvert par un moteur électrique selon la pédale.",
            "Le calculateur limite souvent le moteur (régime et puissance réduits) : rouler prudemment jusqu’au garage.",
            "Boîtier papillon encrassé (nettoyage puis apprentissage des butées).", WIRING, HARNESS),
        new Part("", p("potentiometre papillon", "papillon"), "capteur de position du papillon",
            "Il indique au calculateur l’ouverture du papillon (pied levé, accélération, pleine charge).",
            "On peut rouler en douceur : ralenti instable, trous à l’accélération, plus de coupure d’injection au lever de pied.",
            "Dans PP406 : papillon proche de 0° pied levé, puis montée régulière en appuyant doucement, sans trou.", WIRING,
            "Potentiomètre usé (piste usée à la position la plus utilisée)."),
        new Part("", p("pedale", "accelerateur", "volonte conducteur"), "capteur de pédale d’accélérateur",
            "Il transmet au calculateur l’enfoncement de la pédale.",
            "Le calculateur limite souvent la puissance ou garde le régime au ralenti : rouler prudemment.",
            WIRING, HARNESS),
        new Part("", p("capteur regime", "regime moteur", "capteur de regime", "capteur pmh"), "capteur de régime moteur",
            "Il lit la couronne du volant moteur : régime et position du vilebrequin, indispensables à l’injection et à l’allumage.",
            "Signal absent : le moteur cale ou ne démarre plus. Signal incohérent : ratés, coupures, calages possibles.",
            "Capteur et sa fixation (jeu, limaille sur l’aimant), cible du volant moteur.", WIRING, HARNESS),
        new Part("", p("arbre a cames", "capteur de phase", "reperage cylindre", "capteur de position arbre", "reference cylindre", "capteur de reference"), "capteur d’arbre à cames (repérage cylindre)",
            "Il permet au calculateur de savoir quel cylindre est en compression.",
            "Démarrages plus longs, parfois perte de puissance.", WIRING, HARNESS),
        new Part("", p("vitesse vehicule", "capteur vitesse", "capteur de vitesse"), "capteur de vitesse du véhicule",
            "Sur la boîte de vitesses : il donne la vitesse au compteur et aux calculateurs (ralenti en décélération, régulateur).",
            "On peut rouler ; compteur de vitesse et vitesse affichée par PP406 peuvent être faux ou à zéro.",
            "Capteur sur la boîte et son connecteur.", WIRING),
        new Part("", p("cliquetis"), "détection du cliquetis",
            "Le capteur écoute le bloc moteur ; si l’essence détone (cliquetis), le calculateur retarde l’allumage pour protéger les pistons.",
            "On peut rouler, mais le calculateur retarde l’allumage par sécurité : moins de puissance, plus de consommation. Éviter les fortes charges.",
            "Capteur de cliquetis : serrage sur le bloc et connecteur.", "Carburant : utiliser l’indice d’octane conseillé par Peugeot pour ce moteur.", WIRING),
        new Part("", p("chauffage sonde", "rechauffage sonde"), "chauffage de la sonde à oxygène",
            "La sonde à oxygène n’est efficace que chaude : une résistance la chauffe dès le démarrage.",
            "On peut rouler ; moteur froid, le mélange est moins bien réglé (consommation et pollution un peu plus hautes).",
            "Résistance de chauffage de la sonde (souvent coupée) et son relais ou fusible.", WIRING),
        new Part("", p("sonde a oxygene", "sonde oxygene", "oxygene", "sonde lambda", "lambda"), "sonde à oxygène (lambda)",
            "Elle mesure l’oxygène dans l’échappement pour que le calculateur tienne le mélange équilibré. En aval du catalyseur, elle surveille le catalyseur.",
            "On peut rouler ; le mélange n’est plus corrigé finement : consommation en hausse, pollution, risque de refus au contrôle technique.",
            "Dans PP406 : le bandeau Mélange doit osciller (équilibré) moteur chaud au ralenti.", "Fuite d’échappement avant la sonde.", WIRING),
        new Part("", p("richesse", "adaptation quantite d'air"), "réglage du mélange (richesse)",
            "Le calculateur corrige en permanence la quantité d’essence d’après la sonde à oxygène. Une butée veut dire que la correction est au bout de ce qu’elle peut faire.",
            "On peut rouler ; consommation, ralenti et pollution s’en ressentent. À rechercher sans tarder pour ne pas abîmer le catalyseur.",
            "Butée haute (le calculateur rajoute le maximum d’essence, moteur trop pauvre) : prise d’air après le capteur de pression (durites, joint de collecteur), pression d’essence faible, injecteurs encrassés.",
            "Butée basse (il retire le maximum d’essence, moteur trop riche) : injecteur qui fuit, pression d’essence trop haute, électrovanne de canister bloquée ouverte, sonde à oxygène fatiguée."),
        new Part("", p("canister", "purge", "vapeurs"), "électrovanne de purge du canister",
            "Elle renvoie au moteur les vapeurs d’essence stockées dans le canister (filtre à charbon).",
            "Sans effet sur la conduite en général ; possible odeur d’essence ou ralenti instable si elle reste ouverte.",
            "Électrovanne et ses durites.", WIRING),
        new Part("", p("ralenti", "moteur pas a pas"), "régulation du ralenti",
            "Une vanne laisse passer l’air nécessaire pour tenir le ralenti stable, moteur froid comme chaud, avec la clim ou les phares.",
            "On peut rouler ; ralenti trop haut, trop bas ou instable, calages possibles à l’arrêt.",
            "Butée haute (vanne au maximum, il manque de l’air) : papillon ou vanne de ralenti encrassés, durite bouchée.",
            "Butée basse (vanne au minimum, trop d’air) : prise d’air, papillon qui ne se referme pas.", WIRING),
        new Part("", p("injecteur"), "injecteurs",
            "Ils pulvérisent l’essence (ou le gazole) dans chaque cylindre. « 1/5 » désigne les deux cylindres commandés ensemble.",
            "Ne pas insister : les cylindres concernés ratent, le moteur tremble et l’essence non brûlée peut détruire le catalyseur. Rouler le moins possible.",
            "Connecteurs des injecteurs concernés.", HARNESS, "Bobinage de l’injecteur (à mesurer par un garage)."),
        new Part("", p("shunt allumage", "etage d'allumage"), "étage d’allumage du calculateur",
            "Partie du calculateur qui commande les bobines.",
            "Ratés possibles : ne pas insister si le moteur tremble (catalyseur).",
            "Bobines et leur connecteur avant de soupçonner le calculateur.", "Masses du calculateur moteur."),
        new Part("", p("bobine", "etincelle", "allumage"), "bobines d’allumage",
            "Elles produisent l’étincelle des bougies. « 1/5 » désigne les deux cylindres servis par la même bobine.",
            "Ne pas insister : ratés sur deux cylindres, moteur qui tremble, catalyseur en danger. Rouler le moins possible.",
            "Bobine fêlée ou humide, fils ou capuchons de bougies, bougies usées.", WIRING),
        new Part("", p("rates", "combustion"), "ratés de combustion",
            "Le calculateur a vu un ou plusieurs cylindres mal brûler (accélération irrégulière du vilebrequin).",
            "Si le voyant clignote ou si le moteur tremble : rouler le moins possible, le catalyseur peut être détruit.",
            "Bougies, bobines, injecteurs, prise d’air, compression du cylindre concerné."),
        new Part("", p("catalyseur"), "catalyseur",
            "Le calculateur compare les deux sondes à oxygène pour juger l’efficacité du catalyseur.",
            "On peut rouler ; pollution plus élevée, refus probable au contrôle technique.",
            "Fuite d’échappement, sonde aval, catalyseur usé ou fondu (après des ratés)."),
        new Part("", p("motoventilateur", "groupe moto", "gmv", "ventilateur", "refroidissement"), "motoventilateur de refroidissement",
            "Il refroidit le radiateur quand la voiture roule lentement ou à l’arrêt.",
            "Surveiller la température d’eau dans les bouchons : risque de surchauffe si le ventilateur ne tourne plus.",
            "Relais et fusibles du ventilateur, moteur du ventilateur.", WIRING),
        new Part("", p("debitmetre"), "débitmètre d’air",
            "Il mesure l’air aspiré par le moteur.",
            "Mode secours probable : perte de puissance, fumée. Rouler doucement.", "Débitmètre encrassé ou fatigué.", WIRING),
        new Part("", p("pression carburant", "pression rail", "regulateur de pression", "rail", "haute pression"), "pression de carburant",
            "Le calculateur régule la pression du carburant envoyé aux injecteurs.",
            "Perte de puissance ou calage possible : rouler doucement.", "Filtre à carburant, prise d’air dans le circuit, régulateur et capteur de pression.", WIRING),
        new Part("", p("egr", "recyclage des gaz", "recyclage gaz"), "recyclage des gaz d’échappement (EGR)",
            "Une vanne renvoie une partie des gaz d’échappement à l’admission pour réduire la pollution.",
            "On peut rouler ; perte de puissance ou fumée possibles.", "Vanne EGR encrassée ou grippée, durites de dépression.", WIRING),
        new Part("", p("prechauffage", "bougie de prechauffage", "bougies de prechauffage"), "préchauffage diesel",
            "Les bougies de préchauffage chauffent les cylindres pour démarrer le diesel à froid.",
            "On peut rouler ; démarrages difficiles par temps froid.", "Bougies de préchauffage, boîtier de préchauffage.", WIRING),
        new Part("", p("turbo", "suralimentation"), "turbo (pression de suralimentation)",
            "Le turbo comprime l’air admis.",
            "Le calculateur limite souvent la puissance : rouler doucement.", "Durites de turbo fendues ou déboîtées, électrovanne de commande.", WIRING),
        new Part("", p("antidemarrage", "transpondeur", "identification"), "antidémarrage",
            "Le boîtier antidémarrage reconnaît la clé (transpondeur) et autorise le calculateur moteur à démarrer.",
            "Risque que le moteur refuse de démarrer.", "Essayer la deuxième clé.", "Antenne autour du barillet, pile ou transpondeur de la clé.", WIRING),
        new Part("", p("huile"), "huile",
            "Information de pression, de niveau ou de température d’huile.",
            "Si le voyant de pression d’huile s’allume, arrêter le moteur tout de suite.", "Niveau d’huile à la jauge.", WIRING),
        new Part("", p("embrayage"), "contacteur d’embrayage",
            "Il signale l’appui sur la pédale d’embrayage (régulateur de vitesse, à-coups au passage des vitesses).",
            "On peut rouler ; régulateur de vitesse indisponible.", "Contacteur sous la pédale et son réglage.", WIRING),
        new Part("", p("regulateur de vitesse", "regulation de vitesse", "servoregulateur", "limiteur de vitesse"), "régulateur de vitesse",
            "Le régulateur ou limiteur de vitesse.",
            "On peut rouler ; régulateur ou limiteur indisponible.", "Commodo du régulateur, contacteurs de frein et d’embrayage.", WIRING),
        new Part("", p("contacteur de stop", "contacteur stop", "contacteur frein", "contacteur de frein", "contact frein", "pedale de frein", "feux stop"), "contacteur de stop",
            "Il signale l’appui sur la pédale de frein (feux stop, ABS, régulateur).",
            "Vérifier que les feux stop s’allument : sans eux, rouler est dangereux.", "Contacteur sous la pédale et son réglage, ampoules de stop.", WIRING),
        new Part("", p("consommation carburant", "information consommation"), "information de consommation",
            "Le calculateur moteur envoie la consommation au combiné (ordinateur de bord).",
            "Aucun effet sur le moteur ; l’ordinateur de bord peut afficher une consommation fausse ou rien.",
            "Fil entre le calculateur moteur et le combiné.", WIRING),
        new Part("", p("injection d'air", "injection air", "air secondaire"), "injection d’air à l’échappement",
            "Une pompe souffle de l’air dans l’échappement moteur froid pour chauffer plus vite le catalyseur.",
            "Aucun effet sur la conduite ; pollution plus élevée à froid.", "Pompe à air, sa vanne et ses durites, relais et fusible.", WIRING),
        new Part("", p("jauge a carburant", "jauge carburant", "niveau carburant"), "jauge à carburant",
            "Le capteur à flotteur dans le réservoir donne le niveau d’essence.",
            "Aucun danger mécanique ; le niveau affiché peut être faux : surveiller le kilométrage depuis le plein.",
            "Capteur de jauge (piste usée), connecteur sur le réservoir.", WIRING),
        new Part("", p("demarreur"), "commande du démarreur",
            "Le relais qui alimente le démarreur.",
            "Risque que le moteur ne démarre pas.", "Relais de démarreur, solénoïde du démarreur, câbles.", WIRING),
        new Part("", p("telecodage", "configuration"), "configuration (télécodage) du calculateur",
            "Le calculateur garde la description des équipements de la voiture ; elle ne correspond pas à ce qu’il voit.",
            "Effet variable ; souvent après un changement de calculateur ou d’équipement.", "Configuration à refaire avec un outil Peugeot (PP2000, Diagbox)."),
        new Part("", p("voyant de diagnostic", "voyant diagnostic", "voyant moteur", "temoin de diagnostic"), "voyant de diagnostic moteur",
            "Voyant orange du combiné qui signale un défaut de dépollution ou de moteur.",
            "Le moteur fonctionne, mais un futur défaut ne serait plus signalé.", "Voyant du combiné, connecteur du combiné.", HARNESS),
        new Part("", p("injection carburant", "injection de carburant"), "injection de carburant",
            "Fonction globale de l’injection.",
            "Mode secours possible : rouler doucement et faire lire les autres défauts.", "Relire les autres défauts : ils désignent souvent l’organe en cause.", WIRING),
        new Part("", p("rapport engage", "information rapport"), "information de rapport engagé",
            "Information du rapport de boîte engagé échangée entre calculateurs.",
            AUTO_GEARBOX_DRIVE, WIRING),
        new Part("", p("boite de vitesses automatique", "bva"), "liaison avec la boîte automatique",
            "Le calculateur moteur et celui de la boîte automatique échangent des informations (couple, passage des rapports).",
            AUTO_GEARBOX_DRIVE, "Lire aussi les défauts du calculateur de boîte automatique.", WIRING),
        new Part("", p("compresseur", "climatisation", "refrigeration"), "compresseur de climatisation",
            "Commande d’embrayage du compresseur de climatisation.",
            "Aucun danger pour rouler ; la climatisation ne refroidit plus.", "Charge de gaz de la climatisation, relais et fusible du compresseur.", WIRING),
        new Part("", p("communication", "dialogue", "ligne", "reseau", "liaison", "reception", "distant", "absence de reponse"), "communication entre calculateurs",
            "Les calculateurs s’échangent des informations sur un fil ou un réseau ; l’un d’eux n’a pas reçu ou mal reçu les messages d’un autre.",
            "Effet variable selon l’information perdue ; souvent un défaut fugitif sans suite (batterie faible, contact coupé pendant un échange).",
            "Tension batterie et masses.", "Connecteurs des deux calculateurs concernés.", HARNESS),

        // --- Climatisation ---
        new Part("climate", p("pulseur"), "pulseur d’air",
            "Ventilateur d’habitacle qui souffle l’air dans les aérateurs.",
            CLIMATE_DRIVE, "Moteur du pulseur (balais, roulement) et son module de commande sous la planche de bord.", WIRING),
        new Part("climate", p("mixage"), "volet de mixage (température)",
            "Petit moteur qui mélange l’air chaud et l’air froid pour obtenir la température demandée.",
            CLIMATE_DRIVE, "Moteur de volet et sa tringlerie, volet bloqué.", WIRING),
        new Part("climate", p("distribution"), "volet de distribution",
            "Petit moteur qui envoie l’air vers le pare-brise, les aérateurs ou les pieds.",
            CLIMATE_DRIVE, "Moteur de volet et sa tringlerie, volet bloqué.", WIRING),
        new Part("climate", p("recyclage"), "volet de recyclage",
            "Petit moteur qui choisit entre l’air extérieur et l’air de l’habitacle.",
            CLIMATE_DRIVE, "Moteur de volet et sa tringlerie, volet bloqué.", WIRING),
        new Part("climate", p("solaire"), "capteur d’ensoleillement",
            "Sur la planche de bord, il permet de souffler plus frais quand le soleil tape.",
            CLIMATE_DRIVE, WIRING),
        new Part("climate", p("exterieur"), "sonde de température extérieure",
            "Elle sert à la régulation de la climatisation (et à l’affichage de la température extérieure).",
            CLIMATE_DRIVE, "Sonde derrière le bouclier ou sous un rétroviseur selon le montage.", WIRING),
        new Part("climate", p("evaporateur"), "sonde d’évaporateur",
            "Elle évite que l’évaporateur de climatisation gèle : sans elle, le compresseur est coupé.",
            CLIMATE_DRIVE, WIRING),
        new Part("climate", p("habitacle"), "sonde de température habitacle",
            "Elle mesure la température intérieure pour la régulation automatique.",
            CLIMATE_DRIVE, "Sonde et son petit ventilateur d’aspiration (grille près des commandes).", WIRING),
        new Part("climate", p("touche", "tableau de commande", "tableau commande"), "façade de commande",
            "Touches et boutons de la climatisation.",
            CLIMATE_DRIVE, "Touche restée enfoncée, liquide renversé, façade de commande."),

        // --- ABS ---
        new Part("", p("capteur de roue", "roue"), "capteur de vitesse de roue",
            "Chaque roue a un capteur qui lit une couronne dentée ; l’ABS compare les vitesses pour éviter le blocage.",
            "Le freinage reste normal mais sans ABS (témoin ABS allumé) : prudence sur route mouillée ou glissante.",
            "Capteur et son entrefer, couronne dentée (rouillée, fissurée), roulement de roue avec jeu.", WIRING, HARNESS),
        new Part("", p("abs", "regulation de freinage", "groupe hydraulique"), "ABS",
            "Le système antiblocage des roues.",
            "Le freinage reste normal mais sans ABS : prudence sur route glissante.", WIRING),

        // --- Verrouillage, alarme ---
        new Part("", p("supercondamnation"), "supercondamnation",
            "Verrouillage renforcé qui bloque aussi l’ouverture intérieure des portes.",
            "Attention : une supercondamnation qui reste active empêche d’ouvrir de l’intérieur.", "Relais et moteurs de serrures.", WIRING, HARNESS),
        new Part("", p("decondamnation", "condamnation", "serrure"), "verrouillage des portes",
            "Commande des moteurs de serrures (fermer et ouvrir).",
            "Aucun danger pour rouler ; une porte peut ne plus se verrouiller ou se déverrouiller.",
            "Relais collé, moteurs de serrures, faisceau dans le passage de porte.", WIRING),
        new Part("", p("plafonnier"), "plafonnier",
            "Éclairage intérieur commandé par le boîtier.",
            "Aucun danger ; risque de batterie vidée si l’éclairage reste allumé.", "Ampoule, contacteurs de portes.", HARNESS),
        new Part("", p("alarme", "detecteur presence", "volumetrique"), "alarme",
            "Alarme antivol et détection de présence dans l’habitacle.",
            "Aucun danger pour rouler ; déclenchements intempestifs possibles.", "Capteurs volumétriques, sirène, contacteurs de portes et de capot.", WIRING),

        // --- Suspension, direction, sièges ---
        new Part("", p("angle et vitesse angulaire", "angle volant", "angle du volant", "capteur d'angle"), "capteur d’angle du volant",
            "Il indique à la suspension pilotée de combien et à quelle vitesse le volant tourne.",
            "On peut rouler ; la suspension peut rester dans un mode fixe.", WIRING, HARNESS),
        new Part("", p("hauteur de caisse"), "capteur de hauteur de caisse",
            "Il mesure la hauteur de la voiture pour la suspension pilotée.",
            "On peut rouler ; la suspension peut rester dans un mode fixe.", "Capteur et sa biellette.", WIRING),
        new Part("", p("amortisseur"), "amortisseur piloté",
            "Le calculateur change la fermeté des amortisseurs.",
            "On peut rouler ; l’amortissement peut rester fixe.", "Actionneur en haut de l’amortisseur et son connecteur.", WIRING),
        new Part("", p("direction"), "direction assistée",
            "Assistance de direction.",
            "Si l’assistance disparaît, la direction devient dure : rouler prudemment.", "Niveau du liquide de direction, courroie.", WIRING),
        new Part("", p("siege", "dossier", "assise", "inclinaison", "longitudinal", "retroviseur", "memoire"), "siège ou rétroviseur à mémoire",
            "Moteurs et capteurs de position du siège (ou des rétroviseurs) à mémoire.",
            "Aucun danger pour rouler ; le réglage électrique ou la mémoire peuvent ne plus fonctionner.",
            "Objet coincé sous le siège, connecteurs sous le siège.", WIRING),

        // --- Boîtes automatiques ---
        new Part("", p("convertisseur", "pontage"), "pontage du convertisseur (boîte automatique)",
            "Embrayage du convertisseur qui supprime le glissement à vitesse stabilisée.",
            AUTO_GEARBOX_DRIVE, "Niveau et état de l’huile de boîte.", WIRING),
        new Part("", p("levier", "selecteur", "commutateur", "shift", "keylock", "park", "neutre"), "levier de vitesses (boîte automatique)",
            "Information de position du levier ou verrouillage du levier.",
            AUTO_GEARBOX_DRIVE, "Contacteur multifonction et réglage du câble de levier.", WIRING),
        new Part("", p("turbine", "vitesse entree", "vitesse sortie"), "capteur de vitesse de boîte automatique",
            "Capteur de rotation à l’intérieur de la boîte.",
            AUTO_GEARBOX_DRIVE, WIRING, HARNESS),
        new Part("", p("electrovanne", "regulateur", "pression"), "électrovanne de pilotage",
            "Électrovanne qui commande un organe hydraulique ou pneumatique.",
            "Selon l’organe : effet allant de rien à un mode secours ; voir la conduite de la voiture.",
            "Électrovanne et son connecteur.", HARNESS),

        // --- Calculateur ---
        new Part("", p("calculateur", "eeprom", "checksum", "microprocesseur", "interne"), "calculateur",
            "Le calculateur a détecté une anomalie dans son propre fonctionnement ou dans son alimentation.",
            "Fugitif et isolé : souvent sans suite (batterie faible, coupure). Permanent : le calculateur peut fonctionner en secours ; à faire contrôler.",
            "Tension batterie, fusibles et masses du calculateur.", "Connecteur du calculateur (humidité, broches oxydées).",
            "Effacer puis relire : s’il revient tout de suite moteur tournant, le calculateur lui-même est en cause."),
    };

    /** Type de défaut : motifs (minuscules sans accents) et explication. */
    private static final String[][] TYPES = {
        {"butee haute", "La correction du calculateur est arrivée au maximum dans un sens : il ne peut plus compenser."},
        {"butee basse", "La correction du calculateur est arrivée au maximum dans l’autre sens : il ne peut plus compenser."},
        {"collage", "Le relais semble resté collé (il ne retombe plus quand il le devrait)."},
        {"declenchement", "Un déclenchement a été enregistré."},
        {"absence de signal", "Le calculateur ne reçoit plus du tout le signal : fil coupé, capteur mort ou connecteur débranché."},
        {"absence de communication", "Le calculateur ne reçoit plus les messages d’un autre calculateur."},
        {"coherence", "La valeur lue est impossible ou ne colle pas avec les autres informations (saut brutal, valeur hors des limites possibles, ou en désaccord avec un autre capteur)."},
        {"coherance", "La valeur lue est impossible ou ne colle pas avec les autres informations."},
        {"plausibilite", "La valeur lue n’est pas plausible."},
        {"basse tension", "La tension d’alimentation reçue est trop basse."},
        {"rates", "Des ratés de combustion ont été détectés."},
    };

    private static String plain(String text) {
        String n = Normalizer.normalize(text == null ? "" : text, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return n.toLowerCase(Locale.ROOT).replace('’', '\'').replace('\n', ' ');
    }

    /** Ne garde que le libellé : retire les remarques de décodage ajoutées par PP406 (« Lu 6D09… », « Caractéristique… »). */
    private static String labelOnly(String description) {
        StringBuilder out = new StringBuilder();
        for (String line : (description == null ? "" : description).split("\\r?\\n")) {
            String l = plain(line).trim();
            if (l.startsWith("lu ") || l.startsWith("caracteristique") || l.startsWith("precision") || l.startsWith("contexte")
                || l.startsWith("cette ") || l.startsWith("rattachement") || l.startsWith("ce code") || l.isEmpty()) continue;
            out.append(line.trim()).append('\n');
        }
        return out.toString().trim();
    }

    /** Type de défaut électrique : fil coupé, contact avec le +12 V ou avec la masse, ou combinaisons. */
    private static String electrical(String l) {
        boolean open = l.contains("circuit ouvert") || l.matches(".*(^|[^a-z])co([^a-z]|$).*");
        boolean plus = l.contains("au plus") || l.contains("au positif") || l.contains("cc+");
        boolean ground = l.contains("a la masse") || l.contains("cc-");
        boolean shortAny = l.contains("court-circuit") || l.matches(".*(^|[^a-z])cc([^a-z+-]|$).*");
        List<String> parts = new ArrayList<>();
        if (open) parts.add("un fil coupé ou un connecteur débranché (circuit ouvert)");
        if (plus) parts.add("un fil qui touche le +12 V (court-circuit au plus)");
        if (ground) parts.add("un fil qui touche la masse (court-circuit à la masse)");
        if (parts.isEmpty() && shortAny) parts.add("un court-circuit sur le fil de l’organe");
        if (parts.isEmpty()) return null;
        return "Défaut électrique : le calculateur voit " + String.join(", ou ", parts) + ". La pièce elle-même peut aussi être en cause.";
    }

    private static String type(String l) {
        String e = electrical(l);
        if (e != null) return e;
        for (String[] t : TYPES) if (l.contains(t[0])) return t[1];
        if (l.contains("non precise")) return "Le calculateur ne précise pas le type de défaut.";
        return "Le calculateur signale un fonctionnement anormal de cet organe.";
    }

    private static Part part(String module, String l) {
        for (Part part : PARTS) {
            if (!part.module.isEmpty() && !part.module.equals(module)) continue;
            for (String pattern : part.patterns) if (l.contains(pattern)) return part;
        }
        return null;
    }

    private static String status(String l) {
        if (l.contains("fugitif") || l.contains("intermittent"))
            return "Fugitif : le défaut est apparu puis a disparu ; le calculateur l’a gardé en mémoire, il n’est pas présent en ce moment. "
                + "Une fois isolé (démarrage par grand froid, batterie faible ou débranchée, démarrage aux câbles), il peut être effacé puis surveillé. "
                + "S’il revient souvent, chercher la cause.";
        if (l.contains("permanent"))
            return "Permanent : le défaut était présent au moment de la lecture. Effacé, il reviendra tant que la cause n’est pas réparée.";
        return "";
    }

    /** « du calculateur moteur », « de la climatisation »… */
    private static String ofModule(String module) {
        switch (module == null ? "" : module) {
            case "motor": return "du calculateur moteur";
            case "airbag": return "du calculateur airbag";
            case "climate": return "de la climatisation";
            case "abs5": case "abs53": return "de l’ABS";
            case "keys": return "de l’antidémarrage";
            case "locking": return "du verrouillage et de l’alarme";
            case "suspension": return "de la suspension pilotée";
            case "steering": return "de la direction assistée";
            case "seat": return "du siège à mémoire";
            case "auto4hp20": case "autoal4": return "de la boîte automatique";
            default: return "du calculateur";
        }
    }

    private static List<String[]> sections(String... titleText) {
        List<String[]> out = new ArrayList<>();
        for (int i = 0; i + 1 < titleText.length; i += 2) if (!titleText[i + 1].isEmpty()) out.add(new String[]{titleText[i], titleText[i + 1]});
        return out;
    }

    /** Explication d'une entrée de défaut : module PP406 (motor, airbag, climate…) et description affichée. */
    public static Explanation explain(String module, String description) {
        String label = labelOnly(description);
        String l = plain(label);
        if (l.isEmpty() || l.startsWith("description non confirmee") || l.contains("code inconnu de pp406"))
            return new Explanation("Code non identifié par PP406 : pas d’explication possible.", sections("En clair",
                "PP406 ne connaît pas le libellé de ce code pour ce calculateur : aucune explication plutôt qu’une explication fausse. "
                    + "Noter le code et le calculateur, et le relire avec un outil Peugeot (PP2000, Diagbox)."), false);
        if (l.contains("libelle dependant de la variante")) return variants(module, description);
        if (l.contains("absence de defaut"))
            return new Explanation("Aucun défaut.", sections("En clair", "Le calculateur indique qu’aucun défaut n’est enregistré."), true);
        Part part = part(module, l);
        String what = type(l);
        if (part != null && part.name.startsWith("tension batterie") && (l.contains("coherence") || l.contains("coherance")))
            what = "Le calculateur a vu une tension anormale : en général trop basse (démarrage avec une batterie faible ou très froide), "
                + "trop haute (régulation de l’alternateur) ou qui saute brutalement (mauvais contact sur une cosse ou une masse).";
        StringBuilder checks = new StringBuilder();
        String[] list = part != null ? part.checks : new String[]{WIRING, HARNESS};
        for (String check : list) { if (checks.length() > 0) checks.append('\n'); checks.append("• ").append(check); }
        List<String[]> out;
        String brief;
        if (part != null) {
            brief = capitalize(part.name) + " · " + shortType(l);
            out = sections("En clair", "Organe : " + part.name + ".\n" + part.role + "\n" + what,
                "Fugitif ou permanent", status(l), "Peut-on rouler ?", part.drive, "À vérifier", checks.toString(), "Source", SOURCE);
        } else {
            brief = "Organe " + ofModule(module) + " · " + shortType(l);
            out = sections("En clair", "Défaut " + ofModule(module) + " sur l’organe nommé dans le libellé. " + what,
                "Fugitif ou permanent", status(l), "À vérifier", checks.toString(), "Source", SOURCE);
        }
        return new Explanation(brief, out, part != null);
    }

    /** Code à plusieurs libellés selon la version du calculateur : une explication par libellé possible (lignes « • »). */
    private static Explanation variants(String module, String description) {
        List<String[]> out = new ArrayList<>();
        out.add(new String[]{"En clair", "Ce code a plusieurs libellés possibles selon la version du calculateur ; PP406 ne sait pas lequel s’applique. "
            + "Voici l’explication de chacun."});
        for (String line : (description == null ? "" : description).split("\\r?\\n")) {
            String t = line.trim();
            if (!t.startsWith("•")) continue;
            t = t.substring(1).trim();
            if (plain(t).contains("absence de defaut")) continue;
            Explanation e = explain(module, t);
            StringBuilder text = new StringBuilder(e.brief);
            for (String[] s : e.sections) if (s[0].equals("Peut-on rouler ?")) text.append('\n').append(s[1]);
            out.add(new String[]{"Si c’est « " + t + " »", text.toString()});
        }
        out.add(new String[]{"Source", SOURCE});
        return new Explanation("Libellé différent selon la version du calculateur : voir l’explication complète.", out, false);
    }

    /** Type de défaut en quelques mots, pour la liste. */
    private static String shortType(String l) {
        boolean open = l.contains("circuit ouvert") || l.matches(".*(^|[^a-z])co([^a-z]|$).*");
        boolean plus = l.contains("au plus") || l.contains("au positif") || l.contains("cc+");
        boolean ground = l.contains("a la masse") || l.contains("cc-");
        String kind;
        if (open && (plus || ground)) kind = "fil coupé ou court-circuit";
        else if (open) kind = "fil coupé ou débranché";
        else if (plus || ground || l.contains("court-circuit")) kind = "court-circuit";
        else if (l.contains("butee haute")) kind = "correction au maximum (butée haute)";
        else if (l.contains("butee basse")) kind = "correction au minimum (butée basse)";
        else if (l.contains("absence de signal")) kind = "plus de signal";
        else if (l.contains("communication")) kind = "plus de communication";
        else if (l.contains("coherence") || l.contains("coherance") || l.contains("plausibilite")) kind = "valeur anormale";
        else if (l.contains("collage")) kind = "relais collé";
        else if (l.contains("declenchement")) kind = "déclenchement enregistré";
        else kind = "fonctionnement anormal";
        if (l.contains("fugitif") || l.contains("intermittent")) kind += ", apparu puis disparu";
        else if (l.contains("permanent")) kind += ", présent";
        return kind;
    }

    private static String capitalize(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }
}
