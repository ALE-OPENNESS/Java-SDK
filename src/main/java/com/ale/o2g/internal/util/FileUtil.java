/*
* Copyright 2025 ALE International
*
* Permission is hereby granted, free of charge, to any person obtaining a copy of this 
* software and associated documentation files (the "Software"), to deal in the Software 
* without restriction, including without limitation the rights to use, copy, modify, merge, 
* publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons 
* to whom the Software is furnished to do so, subject to the following conditions:
* 
* The above copyright notice and this permission notice shall be included in all copies or 
* substantial portions of the Software.
* 
* THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING 
* BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND 
* NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, 
* DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, 
* OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
*/
package com.ale.o2g.internal.util;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 *
 */
public class FileUtil {

    /**
     * Returns the last part of a file name received from the server, so that it can not
     * designate another directory.
     */
    static String baseName(String fileName) {
        String name = fileName.substring(Math.max(fileName.lastIndexOf('/'), fileName.lastIndexOf('\\')) + 1).trim();
        if (name.isEmpty() || name.equals(".") || name.equals("..")) {
            throw new IllegalArgumentException("Invalid file name.");
        }
        return name;
    }

    /**
     * Copies a file, with the default access rights of the directory. Without the replace
     * option, a number is added to the name if the destination already exists.
     *
     * @return the file written
     */
    public static Path copy(Path source, Path destination, boolean replace) throws IOException {
        if (replace) {
            try (OutputStream out = Files.newOutputStream(destination)) {
                Files.copy(source, out);
            }
            return destination;
        }

        String fileName = destination.getFileName().toString();
        int dotIndex = fileName.lastIndexOf('.');
        String name = (dotIndex <= 0) ? fileName : fileName.substring(0, dotIndex);
        String extension = (dotIndex <= 0) ? "" : fileName.substring(dotIndex);

        Path target = destination;
        for (int i = 1;; i++) {
            try (OutputStream out = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                Files.copy(source, out);
                return target;
            }
            catch (FileAlreadyExistsException e) {
                target = destination.resolveSibling(String.format("%s (%d)%s", name, i, extension));
            }
        }
    }

    public static Path withTimestamp(Path directory, String fileName) {
        
        fileName = baseName(fileName);

        // Split name and extension
        int dotIndex = fileName.lastIndexOf('.');
        String name = (dotIndex == -1) ? fileName : fileName.substring(0, dotIndex);
        String extension = (dotIndex == -1) ? "" : fileName.substring(dotIndex);

        // Format timestamp: yyyyMMdd-HHmmss
        String timestamp = LocalDateTime.now()
                .format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));

        // Build new filename
        String newFileName = String.format("%s-%s%s", name, timestamp, extension);

        // Resolve against directory
        return directory.resolve(newFileName);
    }
}
