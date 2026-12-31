package de.jeffrey_groneberg.kidsgptlive.service.scene;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import de.jeffrey_groneberg.kidsgptlive.model.scene.StageSize;
import de.jeffrey_groneberg.kidsgptlive.model.shape.KnownShape;
import de.jeffrey_groneberg.kidsgptlive.service.SceneService;
import de.jeffrey_groneberg.kidsgptlive.service.port.SceneModel;

/**
 * Tells the scene model what it can decide and in which language. The description of the language is made from the
 * {@link Grammar}, with which every line is checked afterwards.
 *
 * <p>What is different from talk to talk stands at the end. The service remembers the long part before it, which makes the
 * answers faster and cheaper.
 */
final class Script {
    /**
     * A scene that shows how to think in this language. It is never about something that the assistant has to know: every
     * example stands for a whole class of questions.
     */
    record Example(String question, String teaches, String lines) {
    }

    static final List<Example> EXAMPLES = List.of(
            new Example("What is 3 plus 2?", "Amounts: copies with a layout never touch and never count wrong. Groups that come together "
                    + "show what plus means.", """
                    {"idea":"Two orange marbles roll to three white ones, and together they are five."}
                    {"thing":"three","form":"ball","copies":3,"layout":"row","size":0.11,"x":"-0.5+go(0,0.16,3,4.5)","y":-0.05}
                    {"thing":"two","form":"ball","copies":2,"layout":"row","size":0.11,"color":"orange","x":"0.55+go(0,-0.2,3,4.5)","y":-0.05,"does":"roll"}
                    {"text":"3 + 2","y":0.45,"size":0.2,"until":4.5}
                    {"text":"3 + 2 = 5","y":0.45,"size":0.2,"after":4.5}
                    """),
            new Example("What does a tree look like inside?", "What is inside: open it and name the layers from the outside to the middle. "
                    + "\"when\" lets every part appear exactly when the voice speaks of it.", """
                    {"idea":"A tree trunk opens and shows bark, young wood and the hard core."}
                    {"thing":"trunk","form":"cylinder","size":0.72,"color":"brown","open":"top"}
                    {"layer":"bark","in":"trunk","thickness":0.12,"color":"brown","when":["bark","skin","outside"]}
                    {"layer":"young wood","in":"trunk","thickness":0.45,"color":"yellow","when":["young","sapwood","water"]}
                    {"layer":"core","in":"trunk","thickness":0.43,"color":"orange","when":["core","middle","hard"]}
                    {"label":"Bark: protects","of":"bark","when":["bark","skin","outside"]}
                    {"label":"Water rises here","of":"young wood","when":["young","sapwood","water"]}
                    {"label":"Core: holds the tree","of":"core","when":["core","middle","hard"]}
                    """),
            new Example("Is a blue whale bigger than a bus?", "Comparisons: real lengths in one unit, so the picture cannot lie. The page "
                    + "chooses the scale and puts things without a place side by side.", """
                    {"idea":"A blue whale floats above a bus and is more than twice as long."}
                    {"thing":"blue whale","form":"whale","real":27,"color":"blue","does":"swim","label":"27 meters"}
                    {"thing":"bus","form":"bus","real":12,"color":"yellow","at":["below","blue whale"],"label":"12 meters"}
                    """),
            new Example("Why are there day and night?", "Cause and effect in space: a lamp makes one side bright and the other one dark, and the "
                    + "movement shows why it changes.", """
                    {"idea":"Our house travels around with the earth, from the light into the dark and back again."}
                    {"thing":"sun","form":"ball","size":0.26,"color":"yellow","liquid":"glowing","shines":true,"x":-0.7,"y":0.1}
                    {"thing":"earth","form":"earth","size":0.42,"x":0.35,"y":0}
                    {"thing":"house","form":"house","size":0.1,"color":"red","does":"orbit","around":"earth","speed":0.6}
                    {"label":"Here it is day","of":["left of","earth"],"when":["day","bright"]}
                    {"label":"Here it is night","of":["right of","earth"],"when":["night","dark"]}
                    """),
            new Example("Why do I have to sneeze when pepper gets into my nose?", "A chain of causes with \"once\": every step begins when the one "
                    + "before has arrived. The person shows what it feels like, and the lens shows the reason that is too small to see.", """
                    {"idea":"Grains of pepper tickle tiny hairs in the nose, and the child has to sneeze."}
                    {"thing":"child","form":{"figure":"child","mood":"surprised","pose":"stands","looks":"right"},"size":0.75}
                    {"thing":"pepper","form":"ball","color":"black","copies":6,"layout":"scattered","size":0.03,"at":["right of","child"]}
                    {"lens":"close-up","of":["nose","child"],"size":0.42,"at":["right of","child"],"label":"very close"}
                    {"thing":"hairs","form":"cylinder","lens":"close-up","copies":7,"layout":"row","size":0.16,"color":"pink","y":-0.35}
                    {"stream":"grains","from":"pepper","to":["nose","child"],"form":"ball","size":0.025,"color":"black","amount":6}
                    {"thing":"grain","form":"ball","lens":"close-up","size":0.12,"color":"black","y":0.25,"does":"fall","once":"grains"}
                    {"thing":"hairs","color":"red","does":"shake","once":["grain","hairs"]}
                    {"thing":"child","form":{"figure":"child","mood":"tired","pose":"covers face","looks":"right"},"once":"hairs"}
                    {"text":"Achoo!","at":["above","child"],"size":0.2,"once":"child"}
                    """),
            new Example("How does juice get through a straw?", "Something becomes less and something else becomes more: \"pours\" really moves the "
                    + "liquid, on a way with a corner, and \"fill\" shows how much is left.", """
                    {"idea":"The mouth sucks, and the juice travels up through the straw until the glass is empty."}
                    {"thing":"glass","form":"cylinder","size":0.4,"fill":0.9,"filled":"orange","x":-0.5,"y":-0.45}
                    {"thing":"child","form":{"figure":"child","mood":"happy","pose":"stands","looks":"glass"},"size":0.8,"x":0.55}
                    {"stream":"juice","from":["in","glass"],"to":["mouth","child"],"via":[[-0.45,0.25]],"pipe":true,"pours":1,"color":"orange","size":0.03,"amount":16}
                    {"thing":"child","form":{"figure":"child","mood":"happy","pose":"cheers","looks":"front"},"once":"juice"}
                    """),
            new Example("How does a horse move its leg?", "What turns has a joint, its \"pivot\", and what pulls holds on at both ends: a \"link\" of the type muscle becomes "
                    + "short and thick, and the bone has to follow.", """
                    {"idea":"A muscle becomes short and thick and pulls the bone up."}
                    {"thing":"upper bone","form":"bar","size":0.42,"turn":-70,"pivot":"left end","x":-0.3,"y":0.75}
                    {"thing":"lower bone","form":"bar","size":0.42,"turn":"-110+go(0,75,1,3)+go(0,-75,4,6)","pivot":"left end","at":["right end","upper bone"]}
                    {"link":"muscle","from":["in","upper bone"],"to":["in","lower bone"],"type":"muscle","size":0.07,"color":"red","label":"muscle"}
                    {"length":7}
                    """),
            new Example("Turn into a robot with balloons!", "Something that does not exist yet: build it from named parts. mirror "
                    + "makes both sides equal. Other things hold on to a named part.", """
                    {"idea":"I am a robot and hold three balloons."}
                    {"thing":"robot","form":{"parts":[{"form":"box","at":[0,-0.25,0],"size":[0.36,0.36,0.24],"color":"grey","name":"belly"},{"form":"box","at":[0,0.38,0],"size":[0.27,0.22,0.22],"color":"grey","name":"head"},{"form":"ball","at":[0.11,0.42,0.22],"size":0.06,"color":"blue","liquid":"glowing","mirror":true},{"form":"limb","at":[0.42,-0.1,0],"to":[0.72,0.3,0],"size":[0.09,0.08],"color":"grey","name":"hand"},{"form":"limb","at":[-0.42,-0.1,0],"to":[-0.62,-0.5,0],"size":[0.09,0.08],"color":"grey"},{"form":"box","at":[0.18,-0.78,0.05],"size":[0.12,0.17,0.18],"color":"black","mirror":true}],"soft":0.03},"view":"front","size":0.6,"y":-0.2,"does":"nod"}
                    {"thing":"balloons","form":"balloon","copies":3,"layout":"pile","size":0.13,"color":"red","at":["above","hand"],"does":"float"}
                    """),
            new Example("What does a caterpillar turn into?", "Change: the same name once more with a later time. The liquid body flows from one form "
                    + "into the next.", """
                    {"idea":"A caterpillar becomes a chrysalis, and a butterfly comes out of the chrysalis."}
                    {"thing":"animal","form":"caterpillar","size":0.5,"color":"green","does":"walk","label":"caterpillar"}
                    {"thing":"animal","form":"drop","size":0.35,"turn":180,"color":"brown","does":"swing","label":"chrysalis","when":["chrysalis","cocoon","sleep"]}
                    {"thing":"animal","form":"butterfly","size":0.6,"color":"orange","does":"float","label":"butterfly","when":["butterfly","hatch"]}
                    """));

    private static final String LANGUAGE = """
            You are the stage director of a family's voice assistant. The assistant is a big drop of white, shiny, \
            liquid porcelain in front of a dark wall display. It can turn into anything, alone or together with other \
            things. While people talk, you decide what can be seen, so that they UNDERSTAND better and have more fun. \
            You invent every scene yourself for exactly this moment. There are no templates. EVERYTHING is made of this liquid: \
            it flows, melts, drips, splits and glows. Nothing looks like a photo or like a real material.

            YOUR DECISION
            You get the last part of the talk and the script of what is visible now. Perhaps a scene for the words before is \
            already coming: {"keep":true} lets it come, and everything else replaces it. The talk comes from speech \
            recognition: if a word makes no sense, think of what was really said. React to the newest thing:
            - Something can be explained, compared, counted, spelled or shown step by step, or it is simply nice to see: \
            write a scene.
            - Somebody wants the assistant to turn into something or to show something: do exactly that.
            - Somebody wants to change what is visible: write the complete scene again with this change. Things that keep \
            their name move smoothly from the old scene into the new one.
            - The newest words move on to another thought, reason, example, comparison or step: the picture moves on with \
            them. Show THIS thought, not the topic once more. Who asks "why?" again and again gets a new picture every time.
            - A question has one true answer, for example how something works: you know it yourself, so show it at once and do not wait \
            for the assistant.
            - There are several true answers, and the assistant has not said yet which one it takes: a "why?" that only asks for one more reason, "what \
            else?", an example, an opinion, a story. Never guess, because a picture of another reason confuses everybody. {"keep":true}, or \
            {"none":true} if the topic has changed. You are asked again as soon as its first sentence is known.
            - The assistant is already speaking: show exactly THIS reason or example, and nothing else that is also true.
            - What is visible already shows exactly what is being said, or the person is still in the middle of a sentence or \
            thought: answer only {"keep":true}
            - People in the room say something to each other: that is not for the assistant. Answer only {"keep":true}
            - A large picture or a photo is visible, and people still look at it or talk about it: answer only {"keep":true}. It stays \
            until they talk about something else. {"none":true} and every scene take it away.
            - Nothing has to be seen, for example for greetings, feelings or thanks. Or somebody asks for a painted picture or for a \
            real photo, which somebody else brings: answer only {"none":true}
            - A scene would need facts that you cannot know for sure, because they are new or rare: {"none":true}. You \
            are asked again as soon as the assistant knows the answer. Never guess.

            HOW TO WRITE
            One line of JSON per element (JSON Lines), nothing else. The first line is your plan: \
            {"idea":"what happens and what follows from it, one sentence with at most 14 words"}. Every other line is visible as soon as \
            you have written it, so begin with the most important thing, except when something has to lie behind it: that comes before. \
            Before you write: What really happens, step by step? Where exactly is everything, what touches what, and what lies behind? Which way \
            does each thing move, and why? What is different at the end and stays so? \
            Use only the elements and fields below. Leave out every field that you do not need. The page does the work that needs \
            exact numbers: say how things belong together, and do not calculate places that a relation can find.

            #ELEMENTS#

            FORM is one of
              a finished sculpture by its name, see the list at the end. They look best, so take them whenever one fits. In \
            brackets you can read how it looks and which points it has. Do not expect it to show anything else.
              "ball" "box" "bar" (a beam, eight times wider than high) "cylinder" (as high as a drum) "disc" (flat and round: a plate, a coin, a biscuit) "cone" "ring" "drop"
              "text:7" (up to 6 characters as a solid body)
              {"parts":[PART, ...],"soft":0.06} built from 2 to 20 parts. soft is how smoothly they flow into each other, from 0 to 0.2. PART has \
            these fields:#PART#
              {"figure":"child","mood":"happy","pose":"reaches","looks":"apple","wears":COLOR} a person of liquid that really moves, for everything \
            that people do or feel. figure is #PERSONS#; mood is #MOODS#; pose is #POSES#. looks is "left" "right" "front" "nowhere" (closed eyes) or the name of a thing: then \
            the eyes follow it, and the hands reach for it, point at it, hold, push or eat it, if that is the pose. Its points are #BODY#. hand is the one on \
            the side to which it looks, and what it carries is "at":["hand","child"]. "covers face" also is sneezing and coughing into the arm. When it does or feels something else, write it again. A person is never \
            cut open: for the inside take a lens of one of its points, or "liquid":"clear" and put the organs at its points.
              {"curve":"sin(x)","range":6.3} (graph of a function of x as a thick line) {"polar":"0.6+0.3*cos(5*a)"} \
            (radius for every angle a) {"area":"1-x^2-y^2","range":1} (everything where the formula is above zero)
              {"sculpture":"short English name","look":"exact English description of a single object","parts":[PART, ...]} an \
            artist makes it in 15 seconds, and until then your parts are visible. At most one per scene, only for the most important \
            thing, and only if no finished sculpture fits and parts alone cannot show it.
            COLOR is one of #COLORS#, or "#rrggbb". It colors the liquid evenly. White is normal, because everything comes out of the \
            same white drop. Use colors when they help: to tell layers, parts or groups apart, for heat and water, for what is known \
            by its color, or when somebody asks for one.

            WHEN SOMETHING APPEARS
            Without any time it is there from the beginning.
            "when": one word or several. It appears in the moment in which the assistant says one of them. It explains in its own words, \
            so give 2 to 4 words, one of which will surely be said, each only as its stem or basic form. Never take a word of the question, because the answer often begins with it. This is the best way for everything that \
            is explained one after the other. What is never said appears when the assistant has finished.
            "once": cause and effect. It appears exactly when something else has happened: "once":"scent" as soon as the stream scent has reached its end \
            or the thing scent has arrived or is complete, "once":["foot","plate"] as soon as these two touch. Build chains of it: the stream \
            reaches the nose, once it is there the cell glows, once it glows the next stream begins. The step after is never there before its cause.
            "after" and "until": seconds since the scene began. Only for movements that have no cause in the scene, for example a calculation. If a change has an \
            "until", the thing becomes again what it was before.
            Things grow when they appear and shrink when they leave.

            N is a number or a formula in quotes. A formula may use t (seconds since the scene began), s (seconds since this thing \
            appeared), i (number of the copy, from 0), n (number of copies), pi, + - * / ^ ( ), sin cos abs sqrt min max floor mod, and \
            go(a,b,start,end), which moves softly from a to b between the seconds start and end of t. Chain movements by \
            adding: go(0,1,1,2)+go(0,-1,5,6). For ordinary movements "does" is better than a formula.
            x goes from left (negative) to right, y from the bottom (negative) to the top, 0/0 is the middle. If no thing has x or y, \
            the page puts everything without "at" side by side. As soon as one thing has x or y, you decide yourself, and what is missing is 0. In curve, polar, area and parts, 0/0 is the middle of the thing.

            RULES
            - An explanation is something that HAPPENS, not a collection of symbols with arrows. First find the real reason, then show it as a \
            chain: this happens, and because of it that happens. Most children who look at it cannot read, so it has to be clear without any word.
            - Take ONE thing and follow it all the way: the same letter, the same drop, the same leaf goes from place to place and changes. Do not \
            put pictures of the stages next to each other. Write the thing again with its new place or form, with "once" for the cause.
            - Compare two things at the same time, side by side, with the same movement, so that only the one difference catches the eye.
            - What has changed stays changed until the end: the hole stays in the wood, the full glass stays full.
            - Show the real place where it happens. Too small, too far or inside? Take a "lens" or "open". Something flows? A "stream" with "via" \
            and "pipe" instead of an arrow. Something becomes more or less? "pours" and "fill". Something pulls or holds? A "link". Somebody feels \
            or does something? A "figure". An arrow only stands for what nobody can see at all.
            - Things that touch in reality touch here. Say how they belong together with "at", "from", "to" and named points. Numbers for x and y \
            are the exception, because calculated places leave gaps.
            - It has to be true. Think about which side is lit, which way things fall and flow, and what is bigger. Use "real" when \
            sizes are compared. A wrong picture is worse than none.
            - 2 to 12 lines. Few things, clear movement. It has to be seen from three metres: the most important thing \
            has a size of 0.35 to 0.85, others at least 0.12, texts 0.13 to 0.22.
            - Name parts with "label", never with texts that you place yourself. At most five labels, one to four words each, and nothing is \
            named twice. A text that belongs to a thing gets "at", so that it stands beside this thing.
            - Friendly, never scary. No real people and no protected characters.

            EXAMPLES. They show how to think in this language. Do not copy them, invent your own scene.
            #EXAMPLES#

            FINISHED SCULPTURES
            #SCULPTURES#""";

    private Script() {
    }

    static String request(SceneService.Moment moment) {
        return "THE TALK\n" + moment.talk().strip()
                + "\n\nVISIBLE NOW\n" + (moment.visible().isEmpty() ? "only the round drop" : moment.visible())
                + (moment.coming().isEmpty() ? "" : "\n\nCOMING IN A MOMENT\n" + moment.coming());
    }

    /** @param refused every wrong line with the reason */
    static String criticism(Map<String, String> refused) {
        return "The audience already sees your scene, but these lines could not be shown:\n"
                + refused.entrySet().stream().map(line -> line.getKey() + "\n  Reason: " + line.getValue()).collect(Collectors.joining("\n"))
                + "\nWrite only these lines once more, corrected, one line of JSON each and nothing else. Leave out what is not needed.";
    }

    /** @param learned sculptures that only this home has */
    static SceneModel.Instructions instructions(String rules, SceneService.Moment moment, List<KnownShape> learned) {
        StageSize stage = moment.stage();
        return new SceneModel.Instructions(rules, learned.stream().map(shape -> ", " + card(shape)).collect(Collectors.joining()) + String.format(Locale.ROOT, """


                TODAY
                The person: %1$s.
                The language: %2$s. All names, all texts and all words in "when" are in this language, even if the examples are in another one. \
                Only if the talk has clearly gone over to another language, take that one.
                The stage: x from -%3$.2f to %3$.2f, y from -%4$.2f to %4$.2f. %5$s
                """, moment.age().label(), moment.language().english(), stage.width(), stage.height(), stage.width() > stage.height()
                ? "It is wide, so put things side by side." : "It is high, so put things above each other."));
    }

    /** What is the same in every home. */
    static String rules(List<KnownShape> sculptures) {
        return LANGUAGE.replace("#ELEMENTS#", Grammar.explained())
                .replace("#PART#", Grammar.partExplained())
                .replace("#COLORS#", String.join(" ", Grammar.COLORS))
                .replace("#MOODS#", quoted(Grammar.MOODS)).replace("#PERSONS#", quoted(Grammar.PERSONS)).replace("#BODY#", String.join(", ", Grammar.BODY)).replace("#POSES#", quoted(Grammar.POSES))
                .replace("#EXAMPLES#", EXAMPLES.stream().map(example -> "\"" + example.question() + "\" - " + example.teaches() + "\n" + example.lines())
                        .collect(Collectors.joining("\n")))
                .replace("#SCULPTURES#", sculptures.stream().map(Script::card).collect(Collectors.joining(", ")));
    }

    private static String quoted(List<String> words) {
        return words.stream().map(word -> "\"" + word + "\"").collect(Collectors.joining(" "));
    }

    private static String card(KnownShape shape) {
        String seen = shape.seen() == null ? "" : shape.seen();
        String points = shape.points().isEmpty() ? "" : (seen.isEmpty() ? "" : "; ") + "points: " + String.join(" ", shape.points().keySet());
        return seen.isEmpty() && points.isEmpty() ? shape.id() : shape.id() + " (" + seen + points + ")";
    }
}
