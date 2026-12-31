# Teaching AI gather to see tokens

AI gather needs three files on the phone: the model (`tokens.tflite`), its list of kinds (`tokens.names`) and the measured camera (`tokens.view`).

1. **Collect.** `scripts/bss.sh collect 1 on`, then let the macro gather. It saves two pictures every 6 to 10 seconds, at most 600 per clone, and stops when the
   daemon restarts. Get every field you use, day and night, on every phone. `scripts/bss.sh pictures` copies them to `out/tokens`.
   They show names and chat of other players: do not put them in the repository or anywhere public.
2. **Label.** Open `label.html` in a browser, choose the folder, click the middle of every token, save `labels.json` next to the pictures.
   A token you cannot tell apart is `OtherAbility` or `Other`. Leave out what the camera barely shows. Pictures without tokens matter too.
   On a phone: `python page.py <folder> page.html` packs the pictures into one page; "Copy labels" gives the text for `labels.json`.
   300 pictures are a start. A kind needs 15 examples; with fewer it is taught as "other".
3. **Train**, on a PC, better with a graphics card:
   ```
   pip install torch torchvision pillow litert-torch
   python train.py ../../out/tokens
   python export.py tokens.pt ../../out/model
   python measure.py ../../out/tokens > ../../out/model/tokens.view
   ```
   `train.py` ends with a table for field visits it never saw. "Finds are right" should be above 90%: a token that is not there costs time and drift.
   `measure.py` needs 12 tokens that are on both pictures of a pair, for each camera tilt. Views that are not measured get no steps aside.
4. **Install.** `scripts/bss.sh model out/model`. The daemon notices the files within seconds; then "Step aside for tokens" can be turned on (Fields tab).
   `scripts/bss.sh tokens <picture.png on the phone>` shows what the model finds there and how long it takes, without touching the running macro.

Before there are labels, `python export.py random ../../out/speed` makes an untrained model to measure the phone's speed:
push it to a folder of its own and run `tokens` with a picture and that folder.

`python test_tokens.py` tests all of this on made-up pictures (about a minute). A new kind of token goes into `engine/src/main/resources/tokens.txt` and `label.html`.

The network is MobileNetV3-Small from torchvision (BSD-3) with a small head that marks the middle of tokens.
