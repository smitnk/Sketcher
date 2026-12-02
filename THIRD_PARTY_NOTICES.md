# Third-party notices

Sketcher uses the components below. The same text ships inside the app as
`app/src/main/assets/licenses.txt` and is shown on the About screen.

## 1. informative-drawings line-art model

- File: `app/src/main/assets/models/lineart.onnx`
- Paper: Chan, Durand, Isola. "Learning to generate line drawings that convey geometry and semantics". CVPR 2022.
- Code: https://github.com/carolineec/informative-drawings
- Copyright (c) 2022 Caroline Chan
- Licence: MIT (text below)
- ONNX export: josephrocca, https://huggingface.co/rocca/informative-drawings-line-art-onnx

## 2. ONNX Runtime (`onnxruntime-android` 1.20.0)

- Copyright (c) Microsoft Corporation
- Licence: MIT (text below)
- https://github.com/microsoft/onnxruntime

## 3. AndroidX / Jetpack libraries

core-ktx, activity-compose, lifecycle-viewmodel, exifinterface, test libraries.

- Copyright The Android Open Source Project
- Licence: Apache License 2.0, https://www.apache.org/licenses/LICENSE-2.0

## 4. Jetpack Compose

ui, foundation, material3, runtime and the Compose BOM.

- Copyright The Android Open Source Project
- Licence: Apache License 2.0, https://www.apache.org/licenses/LICENSE-2.0

## 5. Kotlin and kotlinx.coroutines

- Copyright JetBrains s.r.o. and contributors
- Licence: Apache License 2.0, https://www.apache.org/licenses/LICENSE-2.0
- https://github.com/Kotlin/kotlinx.coroutines

## 6. Material Icons (`material-icons-extended`)

- Copyright Google LLC
- Licence: Apache License 2.0, https://www.apache.org/licenses/LICENSE-2.0

## 7. Test images (debug builds only, `app/src/debug/assets/testimages/`)

Not included in release builds. Sources are from scikit-image sample data.

- astronaut.jpg: NASA Great Images (https://flic.kr/p/r9qvLn), Eileen Collins. "No known copyright restrictions, released into the public domain."
- coffee.jpg: photographer Rachel Michetti. "No copyright restrictions. CC0 by the photographer (Rachel Michetti)."
- chelsea.jpg: photographer Stefan van der Walt. "No copyright restrictions. CC0 by the photographer (Stefan van der Walt)."
- rocket.jpg: SpaceX Photos (Flickr). "captured by SpaceX and released in the public domain"
- cartoon.jpg: generated synthetic work, no restrictions.
- toy_grass.jpg: chelsea.jpg (CC0) with a procedural noisy grass texture added at the bottom.

## 8. Lemo-Opuscar (Look presets)

The Atkinson / Bayer / halftone post filters, paper texture and colour-fill misregistration are Kotlin ports of
techniques from the MIT-licensed JavaScript demos of Lemo-Opuscar. Its CC BY-NC style documents are not used.

- Copyright (c) 2026 Lemomo (LemoLab)
- Licence: MIT (full text at the end of this file)
- https://github.com/lemomo-ai/lemo-opuscar

## 9. Coherent-Line-Drawing (Flow lines engine)

`FlowLines.kt` is a Kotlin port of the C++ implementation of Kang, Lee, Chui, "Coherent Line Drawing" (NPAR 2007).
Ported from SSARCandy/Coherent-Line-Drawing (MIT, (c) 2019 HSU,SHU-HSUAN).

- Copyright (c) 2019 HSU,SHU-HSUAN
- Licence: MIT (same terms as the MIT text in this file)
- https://github.com/SSARCandy/Coherent-Line-Drawing

## 10. TEED, Tiny and Efficient Edge Detector (`models/teed.onnx`, "Fast edges" engine)

- Paper: Soria, Sappa, Vintimilla, Velesaca. "Tiny and Efficient Model for the Edge Detection Generalization". ICCV 2023 Workshops.
- Code and BIPED weights (epoch 5): https://github.com/xavysp/TEED
- Copyright (c) 2022 Xavier Soria Poma
- Licence: MIT (same terms as the MIT text below)
- ONNX export with baked-in preprocessing: `tools/model_lab/export_teed.py`

## 11. MTEED (optional download "Fast edges+", not bundled)

- TEED architecture with the Anyline weights `MTEED.pth` by TheMistoAI: https://huggingface.co/TheMistoAI/MistoLine (`Anyline/MTEED.pth`)
- Loader and pre/post-processing reference: ComfyUI-Anyline (MIT)
- Licence of the weights: **CreativeML OpenRAIL++, not MIT.** Use is subject to the OpenRAIL++ use-based restrictions (Attachment A of the licence, https://huggingface.co/stabilityai/stable-diffusion-xl-base-1.0/blob/main/LICENSE.md). In summary you may not use the model to: violate any law; exploit, harm or endanger minors; generate or spread verifiably false information to harm others; generate or spread personal identifiable information that could harm an individual; defame, disparage or harass; make fully automated decisions that affect a person's legal rights; discriminate against or harm individuals or groups based on social behaviour or personal characteristics; exploit the vulnerabilities of a specific group; or for any use intended or likely to cause harm. These restrictions pass on to anyone who receives the model from you. The download is optional.

## 12. Anime2Sketch (optional download "Bold cartoon lines", not bundled)

- Anime2Sketch by Xiaoyu Xiang (Mukosame): https://github.com/Mukosame/Anime2Sketch ("improved" artifact-free weights, converted to ONNX fp16)
- Copyright (c) 2021 Xiaoyu Xiang
- Licence: MIT (same terms as the MIT text below). Used only by the Cartoon line engine; the download is optional.

## 13. LineFiller (algorithm port, "Flat cel" colour fill)

- LineFiller by hepesu: https://github.com/hepesu/LineFiller (trapped-ball fill algorithm, re-implemented in Kotlin)
- Copyright (c) hepesu
- Licence: MIT (same terms as the MIT text below).

## 14. vtracer (algorithm port, MIT, visioncortex)

`VectorTrace.kt` (SVG export of colour layers) ports the boundary tracing, simplification and spline fitting of vtracer.

- Copyright (c) 2020 Tsang Hao Fung (visioncortex)
- Licence: MIT (same terms as the MIT text below)
- https://github.com/visioncortex/vtracer

## 15. AniLines (optional download "AniLines detail", not bundled)

- AniLines Anime Lineart Extractor by zhenglinpan: https://github.com/zhenglinpan/AniLines-Anime-Lineart-Extractor (detail weights, converted to ONNX fp16)
- Licence: MIT (same terms as the MIT text below). Used by the Cartoon and AI line art engines; the download is optional.

## 19. MangaLineExtraction (optional download "Manga clean lines", not bundled)

- MangaLineExtraction_PyTorch by ljsabc (Chengze Li), Copyright (c) 2021 Miaomiao Li: https://github.com/ljsabc/MangaLineExtraction_PyTorch (erika.pth weights, converted to ONNX fp16). Paper: "Deep extraction of manga structural lines", SIGGRAPH 2017.
- Licence: MIT (same terms as the MIT text below). Used only by the Cartoon line engine; the download is optional.

## MIT License

The text below applies to items 1, 2, 12, 15 and 19. The copyright lines for each are given in their sections above.

```
Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## MIT License (item 8: Lemo-Opuscar)

```
MIT License

Copyright (c) 2026 Lemomo (LemoLab)

Permission is hereby granted, free of charge, to any person obtaining a copy of this software and
associated documentation files (the "Software"), to deal in the Software without restriction, including
without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the
following conditions:

The above copyright notice and this permission notice shall be included in all copies or substantial
portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT
LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO
EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER
IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE
USE OR OTHER DEALINGS IN THE SOFTWARE.
```

## 16. Fraunces (bundled fonts `res/font/fraunces_regular.ttf`, `fraunces_semibold.ttf`; static 72pt cuts)

- Copyright 2018 The Fraunces Project Authors (https://github.com/undercasetype/Fraunces)
- Licence: OFL-1.1 (SIL Open Font License 1.1, text below)
- https://github.com/undercasetype/Fraunces

## 17. Plus Jakarta Sans (bundled fonts `res/font/plusjakartasans_regular.ttf`, `_medium.ttf`, `_semibold.ttf`)

- Copyright 2020 The Plus Jakarta Sans Project Authors (https://github.com/tokotype/PlusJakartaSans)
- Licence: OFL-1.1 (SIL Open Font License 1.1, text below)
- https://github.com/tokotype/PlusJakartaSans

## 18. JetBrains Mono (bundled font `res/font/jetbrainsmono_regular.ttf`)

- Copyright 2020 The JetBrains Mono Project Authors (https://github.com/JetBrains/JetBrainsMono)
- Licence: OFL-1.1 (SIL Open Font License 1.1, text below)
- https://github.com/JetBrains/JetBrainsMono

## SIL Open Font License 1.1 (items 16 to 18)

The copyright line for each is given in its section above. The licence text is the same for all three.

```
Copyright 2018 The Fraunces Project Authors (https://github.com/undercasetype/Fraunces)

This Font Software is licensed under the SIL Open Font License, Version 1.1.
This license is copied below, and is also available with a FAQ at:
http://scripts.sil.org/OFL


-----------------------------------------------------------
SIL OPEN FONT LICENSE Version 1.1 - 26 February 2007
-----------------------------------------------------------

PREAMBLE
The goals of the Open Font License (OFL) are to stimulate worldwide
development of collaborative font projects, to support the font creation
efforts of academic and linguistic communities, and to provide a free and
open framework in which fonts may be shared and improved in partnership
with others.

The OFL allows the licensed fonts to be used, studied, modified and
redistributed freely as long as they are not sold by themselves. The
fonts, including any derivative works, can be bundled, embedded, 
redistributed and/or sold with any software provided that any reserved
names are not used by derivative works. The fonts and derivatives,
however, cannot be released under any other type of license. The
requirement for fonts to remain under this license does not apply
to any document created using the fonts or their derivatives.

DEFINITIONS
"Font Software" refers to the set of files released by the Copyright
Holder(s) under this license and clearly marked as such. This may
include source files, build scripts and documentation.

"Reserved Font Name" refers to any names specified as such after the
copyright statement(s).

"Original Version" refers to the collection of Font Software components as
distributed by the Copyright Holder(s).

"Modified Version" refers to any derivative made by adding to, deleting,
or substituting -- in part or in whole -- any of the components of the
Original Version, by changing formats or by porting the Font Software to a
new environment.

"Author" refers to any designer, engineer, programmer, technical
writer or other person who contributed to the Font Software.

PERMISSION & CONDITIONS
Permission is hereby granted, free of charge, to any person obtaining
a copy of the Font Software, to use, study, copy, merge, embed, modify,
redistribute, and sell modified and unmodified copies of the Font
Software, subject to the following conditions:

1) Neither the Font Software nor any of its individual components,
in Original or Modified Versions, may be sold by itself.

2) Original or Modified Versions of the Font Software may be bundled,
redistributed and/or sold with any software, provided that each copy
contains the above copyright notice and this license. These can be
included either as stand-alone text files, human-readable headers or
in the appropriate machine-readable metadata fields within text or
binary files as long as those fields can be easily viewed by the user.

3) No Modified Version of the Font Software may use the Reserved Font
Name(s) unless explicit written permission is granted by the corresponding
Copyright Holder. This restriction only applies to the primary font name as
presented to the users.

4) The name(s) of the Copyright Holder(s) or the Author(s) of the Font
Software shall not be used to promote, endorse or advertise any
Modified Version, except to acknowledge the contribution(s) of the
Copyright Holder(s) and the Author(s) or with their explicit written
permission.

5) The Font Software, modified or unmodified, in part or in whole,
must be distributed entirely under this license, and must not be
distributed under any other license. The requirement for fonts to
remain under this license does not apply to any document created
using the Font Software.

TERMINATION
This license becomes null and void if any of the above conditions are
not met.

DISCLAIMER
THE FONT SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO ANY WARRANTIES OF
MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT
OF COPYRIGHT, PATENT, TRADEMARK, OR OTHER RIGHT. IN NO EVENT SHALL THE
COPYRIGHT HOLDER BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
INCLUDING ANY GENERAL, SPECIAL, INDIRECT, INCIDENTAL, OR CONSEQUENTIAL
DAMAGES, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING
FROM, OUT OF THE USE OR INABILITY TO USE THE FONT SOFTWARE OR FROM
OTHER DEALINGS IN THE FONT SOFTWARE.
```
