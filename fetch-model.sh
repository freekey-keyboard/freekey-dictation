#!/bin/sh
# Downloads Cohere Transcribe 2.0 Nano, exported to int8 ONNX for sherpa-onnx, into model/cohere and checks it.
set -e
cd "$(dirname "$0")"
mkdir -p model/cohere
# A fixed revision: the files of "main" could change under the same names.
base=https://huggingface.co/csukuangfj/sherpa-onnx-cohere-transcribe-2.0-nano-int8/resolve/e8087fbfca7657daa7b26e19b91f4c4ce4f366ac
for f in cohere-encoder.int8.onnx cohere-decoder.int8.onnx tokens.txt; do
    # An interrupted download leaves only a .part, never a file that looks complete.
    [ -f model/cohere/$f ] || { curl -fL -o model/cohere/$f.part "$base/$f" && mv model/cohere/$f.part model/cohere/$f; }
done
sha256sum -c <<SUMS
7625f9d004119645e2060e4838ac89eeece62b7908d69b210a4d33af56723104  model/cohere/cohere-encoder.int8.onnx
2cf352c3c11f894d5bee528a5adbaa66751dd541655996085e3fb0d7a52ed706  model/cohere/cohere-decoder.int8.onnx
21ab6cd6f8e45f78021764f2e904e66434ff3a82508463a7f0a218eada320899  model/cohere/tokens.txt
SUMS
