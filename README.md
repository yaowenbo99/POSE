# POSE: Fast and Approximate Kernelized Parallel Coordinates Visualization

This repository provides a **Java implementation of POSE**, a *polynomial series expansion* framework for generating **Kernelized Parallel Coordinates Visualization (KPCV)** with a **per-pixel absolute error guarantee**.

POSE supports two instantiations:
- **POSE_Taylor** (`--methodId 1`)
- **POSE_Chebyshev** (`--methodId 2`)

---

## Project Structure (core entry points)

- `src/main/java/com/data/Main.java`  
  CLI entry point. Parses/validates arguments, runs the pipeline with a timeout guard.
---


## Requirements

### Software
- **OS:** Linux / macOS / Windows
- **Java:** **JDK 1.8**
- **Build tool:** Maven **3.6**

---

## Note

- Please replace with dataset location and save path for your own preference. 
