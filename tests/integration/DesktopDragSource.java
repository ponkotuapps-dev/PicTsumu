import java.awt.Color;
import java.awt.dnd.DnDConstants;
import java.awt.dnd.DragGestureEvent;
import java.awt.dnd.DragSource;
import java.awt.dnd.DragSourceAdapter;
import java.awt.dnd.DragSourceDropEvent;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.io.File;
import java.util.Arrays;
import java.util.List;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

/** Disposable external drag source for the Xvfb integration test. */
public final class DesktopDragSource {
    public static void main(String[] args) {
        int action = args[0].equals("move") ? DnDConstants.ACTION_MOVE : DnDConstants.ACTION_COPY;
        List<File> files = Arrays.stream(args).skip(1).map(File::new).toList();
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("PicTsumu drag test source");
            JLabel label = new JLabel("Drag", SwingConstants.CENTER);
            label.setOpaque(true);
            label.setBackground(Color.ORANGE);
            frame.add(label);
            frame.setUndecorated(true);
            frame.setBounds(930, 160, 150, 150);
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            Transferable data = new Transferable() {
                public DataFlavor[] getTransferDataFlavors() { return new DataFlavor[]{DataFlavor.javaFileListFlavor}; }
                public boolean isDataFlavorSupported(DataFlavor flavor) { return DataFlavor.javaFileListFlavor.equals(flavor); }
                public Object getTransferData(DataFlavor flavor) throws java.io.IOException {
                    if (args[0].equals("fail")) {
                        System.out.println("INJECTED_TRANSFER_FAILURE");
                        System.out.flush();
                        throw new java.io.IOException("injected transfer failure");
                    }
                    return files;
                }
            };
            DragSource.getDefaultDragSource().createDefaultDragGestureRecognizer(label, action, (DragGestureEvent event) ->
                event.startDrag(null, data, new DragSourceAdapter() {
                    @Override public void dragDropEnd(DragSourceDropEvent result) {
                        System.out.println("RESULT " + result.getDropSuccess() + " " + result.getDropAction());
                        System.out.flush();
                        frame.dispose();
                    }
                }));
            frame.setVisible(true);
            System.out.println("READY");
            System.out.flush();
        });
    }
}
