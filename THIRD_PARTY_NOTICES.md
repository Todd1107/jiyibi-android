# Third-Party Notices

## PaddleOCR PP-OCRv4 Models

- Model weights: PaddleOCR PP-OCRv4
- Upstream project: https://github.com/PaddlePaddle/PaddleOCR
- ONNX export obtained from the audited Apache-2.0 project:
  https://github.com/benyshen/realtime-ocr-android
- License: Apache-2.0
- Files:
  - `ch_PP-OCRv4_det_infer.onnx`
  - `ch_PP-OCRv4_rec_infer.onnx`
  - `ch_ppocr_mobile_v2.0_cls_infer.onnx`
  - `ppocr_keys_v1.txt`
- SHA-256:
  - `D2A7720D45A54257208B1E13E36A8479894CB74155A5EFE29462512D42F49DA9`
  - `48FC40F24F6D2A207A2B1091D3437EB3CC3EB6B676DC3EF9C37384005483683B`
  - `E47ACEDF663230F8863FF1AB0E64DD2D82B838FCEB5957146DAB185A89D6215C`
  - `28B2362AD4AB2DC38769AA72FEB535E3A9DDB3FD2A7585A05920E6393B1DC7F7`

## Android ONNX OCR Pipeline

- Source: https://github.com/benyshen/realtime-ocr-android
- Commit: `9c6076b98c18d043b79dfa43859137201ab69e54`
- License: Apache-2.0
- Used files were reviewed and modified for this project:
  - package namespace changed to `com.example.accounting_app.ocr`
  - OCR text removed from log output
  - runtime restricted to bundled local models

## Android UI

- Miuix and Miuix Icons 0.8.8, Apache-2.0, https://github.com/compose-miuix-ui/miuix
- Jetpack Compose and Material Icons, Apache-2.0, Google Maven

## Runtime Dependencies

- ONNX Runtime Android `1.31.0`, MIT, Maven Central
- OpenCV Android `4.12.0`, Apache-2.0, Maven Central

The OCR path performs no network requests and contains no cloud OCR fallback.
Android Gradle builds verify all four model files against the SHA-256 values above
before the build proceeds.

## Release inventory

The [bundled catalog](app/src/main/assets/licenses/catalog.json) maps resolved release modules, desugaring, models and native components to project sources and local license files. The About screen displays the catalog offline. See [the license directory](app/src/main/assets/licenses/) for copyright statements, Classpath and LLVM exceptions, and ONNX Runtime's upstream third-party notices. Upstream notices can include components for platforms other than Android.

This software is based in part on the work of the Independent JPEG Group.
