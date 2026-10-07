# POSE: Fast and Approximate Kernelized Parallel Coordinates Visualization

This repository provides a Java implementation of **POSE** (**PO**lynomial **S**eries **E**xpansion), a framework for approximate Kernelized Parallel Coordinates Visualization (KPCV) with a user-specified error target.

Two polynomial methods are supported:

- **POSE_Taylor**: `--methodId 1`
- **POSE_Chebyshev**: `--methodId 2`

The implementation follows two phases:

1. **Error Guarantee**: choose the cutoff length `r_c` and polynomial order `u` from the error target.
2. **Execution**: interpolate lines into pixel counts, build monomial prefix sums, and evaluate density for each adjacent axis pair.

## Project Structure

```text
src/main/java/com/data/
    Main.java                   Command-line entry point and timeouts.
    RunConfig.java              Runtime parameters and defaults.
    MainStart.java              Data loading, axis-pair execution.
    Do/Pose.java                Coefficients, prefix sums and density evaluation.
    Do/OrderParams.java         Cutoff and polynomial-order selection.
    Utils/DataLoader.java       CSV/XLSX data loading.
    Utils/RuntimeBreakdown.java Runtime measurements.
    Utils/SaveResult.java       Density output.
```

## Requirements and Build

- Java JDK 8 or newer
- Maven 3.6 or newer

From the repository root:

```bash
mvn -q -DskipTests package
```

The executable JAR is `target/POSE-1.0-SNAPSHOT.jar`. Run `mvn test` to execute the tests.

## Dataset

Use `--input` to provide a CSV or XLSX file and `--outputDir` to choose the output directory. No source changes are required. 



## Run

These small examples use the included data files.

Chebyshev:

```bash
java -jar target/POSE-1.0-SNAPSHOT.jar \
  --input examples/sample.csv --outputDir result/chebyshev \
  --methodId 2 --nrows 6 --x_res 9 --y_res 8 --errorA 0.1
```

Taylor:

```bash
java -jar target/POSE-1.0-SNAPSHOT.jar \
  --input examples/sample.xlsx --outputDir result/taylor \
  --methodId 1 --nrows 6 --x_res 9 --y_res 8 --errorA 0.1
```

## CLI Parameters

| Parameter | Default | Meaning                                                  |
| --- | --- |----------------------------------------------------------|
| `--input` | Required | Input CSV/XLSX path                                      |
| `--outputDir` | `result` | Output directory                                         |
| `--methodId` | `2` | `1`: Taylor; `2`: Chebyshev                              |
| `--datasetId` | `1` | Dataset label stored in the run record                   |
| `--nrows` | `768` | Maximum valid rows to load                               |
| `--x_res` | `640` | Output width in pixels                                   |
| `--y_res` | `480` | Output height in pixels                                  |
| `--errorA` | `0.1` | Absolute error target per axis pair                      |
| `--weight` | `1.0` | Weight                                                   |
| `--bandwidthScale` | `1.0` | Bandwidth ratio                                          |
| `--threadMode` | `single` | `single` or `multi`                                      |
| `--threads` | `1` / available processors | Requested workers in single / multi mode                 |
| `--timeoutSec` | `3600` | Calculation timeout in seconds                           |
| `--dims` | All named columns | Use the first N named columns, N >= 2                    |
| `--dimSelection` | Unset | Select original column indices, e.g. `0,2,4`             |
| `--axisOrder` | Selection order | Order selected axes, e.g. `4,0,2`                        |
| `--axisOrders` | Unset | Multiple orders, e.g. `'0,1,2;0,2,1'`, with pair caching |
| `--dimAnalysis` | Off | Sweep dimension counts from 2 to all named columns       |
| `--compareScan` | Off | Compare with exact                                       |
| `--help` | Off | Show usage and exit                                      |



## Output and Runtime Breakdown

The program writes a sparse density JSON file. Each positive-density pixel is stored as:

```json
{
  "data1": { "x": 10, "y": 20, "density": 0.123 }
}
```
x and y are pixel coordinates in the output density matrix.



