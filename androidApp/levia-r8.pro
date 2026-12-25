# Commons Compress registers extra-field classes via reflection when a clean
# install first unpacks the embedded Python and FFmpeg distributions.
-keep class * implements org.apache.commons.compress.archivers.zip.ZipExtraField {
    public <init>();
}
