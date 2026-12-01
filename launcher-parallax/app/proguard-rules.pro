# The launcher has no reflection and no serialised classes, so R8 needs no keep rules of its own.
# Views inflated from XML are referenced by name in the layouts; the Android plugin's own rules keep
# their (Context, AttributeSet) constructors.
