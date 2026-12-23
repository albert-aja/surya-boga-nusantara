package com.sbn.qc;

record BlastRadiusRequest(Integer maxDepth, Boolean acceptTruncated) { }

record BlastRadiusResult(int findingsAdded, int lotsInGraph, boolean truncated) { }
