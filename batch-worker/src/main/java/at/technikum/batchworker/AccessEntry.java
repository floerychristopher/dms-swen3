package at.technikum.batchworker;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.XmlTransient;
import jakarta.xml.bind.annotation.adapters.CollapsedStringAdapter;
import jakarta.xml.bind.annotation.adapters.XmlAdapter;
import jakarta.xml.bind.annotation.adapters.XmlJavaTypeAdapter;
import org.springframework.batch.infrastructure.item.ItemCountAware;

import java.time.OffsetDateTime;

/** Ein access-Element der XML-Datei. Leerraum wird wie beim XSD-Typ xs:token zusammengefasst. */
@XmlRootElement(name = "access")
@XmlAccessorType(XmlAccessType.FIELD)
public class AccessEntry implements ItemCountAware {
    @XmlAttribute
    @XmlJavaTypeAdapter(TimestampAdapter.class)
    OffsetDateTime timestamp;
    @XmlAttribute
    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    String principal;
    @XmlAttribute
    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    String resource;
    @XmlAttribute
    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    String action;
    @XmlAttribute
    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    String outcome;
    /** Position in der Datei, beginnend bei 1. */
    @XmlTransient
    int number;

    @Override
    public void setItemCount(int count) {
        number = count;
    }

    static class TimestampAdapter extends XmlAdapter<String, OffsetDateTime> {
        @Override
        public OffsetDateTime unmarshal(String value) {
            return OffsetDateTime.parse(value.strip());
        }

        @Override
        public String marshal(OffsetDateTime value) {
            return value.toString();
        }
    }
}
