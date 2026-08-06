# POSE: Fast and Approximate Kernelized Parallel Coordinates Visualization

This repository provides a Java implementation of **POSE** (**PO**lynomial
**S**eries **E**xpansion), a fast framework for generating approximate Kernelized
Parallel Coordinates Visualization (KPCV) with error guarantee.

POSE supports two polynomial instantiations:

- **POSE_Taylor**: `--methodId 1`
- **POSE_Chebyshev**: `--methodId 2`

The implementation follows the two-phase design in the paper:

1. **Error-guarantee phase**: choose the cutoff length `r_c` and polynomial
   order `u` from the target error bound.
2. **Execution phase**: interpolate parallel-coordinate lines into pixels,
   build monomial prefix-sum sets, and evaluate the approximate density field
   on the image grid.

## Project Structure

```text
src/main/java/com/data/Main.java
    Command-line entry point and timeout guard.

src/main/java/com/data/MainStart.java
    End-to-end POSE pipeline: dataset loading, line interpolation,
    per-axis-pair execution, and density merging.

src/main/java/com/data/Do/Pose.java
    Core POSE execution for one adjacent axis pair. It prepares Taylor or
    Chebyshev coefficients, builds prefix sums, and evaluates density.

src/main/java/com/data/Do/OrderParams.java
    Parameter selection for cutoff length r_c, order u, lambda, and rho.

src/main/java/com/data/Utils/DataLoader.java
    CSV/XLSX numeric data loader.

src/main/java/com/data/Utils/SaveResult.java
    JSON density output writer.
```

## Requirements

- Java JDK 8 or newer
- Maven 3.6 or newer

## Build

From the repository root:

```bash
mvn -q -DskipTests package
```

The shaded executable JAR will be written to:

```text
target/POSE-1.0-SNAPSHOT.jar
```

## Configure a Dataset

The anonymous version intentionally does not hard-code local dataset paths.
Before running, configure your dataset in:

```text
src/main/java/com/data/MainStart.java
```

Inside `parseDataset(...)`, map a `datasetId` to your CSV/XLSX file path, for
example:

```java
switch (datasetId) {
    case 1:
        fileName = "/path/to/your/dataset.csv";
        break;
    default:
        fileName = "";
}
```

The loader expects the first row to be headers and loads numeric columns. Rows
with missing or non-numeric values in selected columns are skipped.

You should also set meaningful output names in:

```text
src/main/java/com/data/Utils/SaveResult.java
```

Replace the placeholder `methodName` and `dataSetName` values before saving
experiment outputs.

## Run

Example Chebyshev run:

```bash
java -jar target/POSE-1.0-SNAPSHOT.jar \
  --methodId 2 \
  --datasetId 1 \
  --nrows 768 \
  --x_res 640 \
  --y_res 480 \
  --errorA 0.1 \
  --weight 1.0 \
  --timeoutSec 3600
```

Example Taylor run:

```bash
java -jar target/POSE-1.0-SNAPSHOT.jar \
  --methodId 1 \
  --datasetId 1 \
  --nrows 768 \
  --x_res 640 \
  --y_res 480 \
  --errorA 0.1 \
  --weight 1.0
```

## CLI Parameters

| Parameter | Default | Meaning                                                        |
| --- | ---: |----------------------------------------------------------------|
| `--methodId` | `2` | `1` for POSE_Taylor, `2` for POSE_Chebyshev                    |
| `--datasetId` | `1` | Dataset mapping id configured in `MainStart.parseDataset(...)` |
| `--nrows` | `768` | Number of valid data rows to load                              |
| `--x_res` | `640` | Output width in pixels                                         |
| `--y_res` | `480` | Output height in pixels                                        |
| `--errorA` | `0.1` | Error target epsilon                                           |
| `--weight` | `1.0` | Weight `w`                                                     |
| `--timeoutSec` | `3600` | Safety timeout for the density calculation                     |

## Output

The program writes a sparse density JSON file. Each positive-density pixel is
stored as:

```json
{
  "data1": {
    "x": 10,
    "y": 20,
    "density": 0.123
  }
}
```

`x` and `y` are pixel coordinates in the output density matrix. The JSON schema
contains density entries only.



