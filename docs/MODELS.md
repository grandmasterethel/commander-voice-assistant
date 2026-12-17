# Speech models hosted by Commander

Commander downloads optional speech-recognition models from its own GitHub releases, so a model can't
change or disappear underneath the app. Each download is checked against the SHA-256 below before it's used.

## Kroko streaming models (release `models-kroko-001`)

By **Banafo** (Kroko ASR, https://huggingface.co/Banafo/Kroko-ASR), community models 001 (September 2025),
licensed **CC BY-SA** as stated by Banafo; our packages are shared under the same licence. The models are
unchanged: Banafo's single-file container (the "64-L" variant: 128-frame chunks, the same delay as
sherpa-onnx's English Kroko package) is unpacked into `encoder.onnx`, `decoder.onnx`, `joiner.onnx` and
`tokens.txt` for sherpa-onnx. Each archive contains a README with the original file name and SHA-256.

These are newer and larger (about 147 million parameters, int8) than the August 2025 Kroko packages in
sherpa-onnx's model collection. In a test with synthesised speech they transcribed typical assistant
commands correctly in English, French, Italian, Spanish, German, Dutch and Portuguese. Commander
uses all of these plus Swedish; Turkish and Hebrew are hosted but not yet used.

| Language | Archive | Size | SHA-256 |
|---|---|---|---|
| English | `kroko-en-001.tar.gz` | 118 MB | `83d88c903ddcbb23f3bbd070404b8046ee5bf37ff0f5e9e8de9c8a6ea616ee9e` |
| French | `kroko-fr-001.tar.gz` | 119 MB | `06c4c6b465fe8cf531ec48a1ff2ee8597e2199ac79f2808b14fdabe4115b06a1` |
| Italian | `kroko-it-001.tar.gz` | 119 MB | `43248f23e479c59dd9813fdb2ed1f199aa1110303f52b996771bfb72b7c253c3` |
| Spanish | `kroko-es-001.tar.gz` | 119 MB | `1b0013cb9914947a781374654ac0ae67946cf6343bc3b2f57732b9e89408ccc8` |
| German | `kroko-de-001.tar.gz` | 117 MB | `6616c0810901685a7abe7899fec6978053dc0b9de4dbfe209a578a320811cfa0` |
| Dutch | `kroko-nl-001.tar.gz` | 120 MB | `7c97c9f065e963cfad6658d863e3c164ba463192d4e9123e8db3ed644a3a2313` |
| Portuguese | `kroko-pt-001.tar.gz` | 118 MB | `210fb61f1ba65b0a544922196b0a07dcc93c1a3c3565dd8f6f61a77fd052622b` |
| Swedish | `kroko-sv-001.tar.gz` | 119 MB | `2607131dcc71b9c03fb8502e57b7841c31ad43f3d94935c3857e0c8d3a779f66` |
| Turkish | `kroko-tr-001.tar.gz` | 118 MB | `48471fd8c9b29de02658bffd3a09ee1d224e3549e8b01a5fcc40dcd941881615` |
| Hebrew | `kroko-he-001.tar.gz` | 119 MB | `1b9d19bac31efd49624a2bbe5df10083a7070e77760d5f1fc2a7a19dd6375489` |

To repeat the packaging: download the `Kroko-XX-Community-64-L-Streaming-001.data` file, check its SHA-256
against Hugging Face's, and split it: a little-endian uint32 header length, a JSON header (`"free": true`),
then four blocks (encoder, decoder, joiner, tokens), each a little-endian uint32 length followed by the bytes.
