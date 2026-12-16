package com.hockeysim.engine.storage;

import java.util.List;

public record Migration(int version, String name, List<String> statements) {}
