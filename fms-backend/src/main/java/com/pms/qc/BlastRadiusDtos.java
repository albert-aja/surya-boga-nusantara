package com.pms.qc;

record BlastRadiusRequest(Integer maxDepth) { }

record BlastRadiusResult(int findingsAdded, int lotsInGraph, boolean truncated) { }
